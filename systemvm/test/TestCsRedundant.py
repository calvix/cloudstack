# Licensed to the Apache Software Foundation (ASF) under one
# or more contributor license agreements.  See the NOTICE file
# distributed with this work for additional information
# regarding copyright ownership.  The ASF licenses this file
# to you under the Apache License, Version 2.0 (the
# "License"); you may not use this file except in compliance
# with the License.  You may obtain a copy of the License at
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing,
# software distributed under the License is distributed on an
# "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
# KIND, either express or implied.  See the License for the
# specific language governing permissions and limitations
# under the License.

import os
import shutil
import subprocess
import tempfile
import unittest
from unittest import mock
from cs.CsRedundant import CsRedundant
from cs.CsConfig import CsConfig
from cs.CsDatabag import CsCmdLine
import merge


class TestCsRedundant(unittest.TestCase):

    def setUp(self):
        merge.DataBag.DPATH = "."
        self.cmdline = CsCmdLine("cmdline", {})

    def test_init(self):
        csconfig = CsConfig()
        csconfig.cl = self.cmdline
        csconfig.set_address()

        csredundant = CsRedundant(csconfig)
        self.assertTrue(csredundant is not None)

    class FakeInterface:
        def __init__(self, device, gateway, vrrp=True, added=True):
            self.device = device
            self.gateway = gateway
            self.vrrp = vrrp
            self.added = added

        def needs_vrrp(self):
            return self.vrrp

        def is_added(self):
            return self.added

        def is_guest(self):
            return self.vrrp

        def get_device(self):
            return self.device

        def get_gateway_cidr(self):
            return self.gateway + "/24"

        def get_broadcast(self):
            return self.gateway.rsplit(".", 1)[0] + ".255"

    def _collect(self, interfaces, device="eth2"):
        csconfig = CsConfig()
        csconfig.cl = self.cmdline
        csconfig.set_address()
        csredundant = CsRedundant(csconfig)
        csredundant.address.get_interfaces = lambda: interfaces
        return csredundant._collect_ips(device)

    def test_only_the_first_guest_address_is_advertised(self):
        eth1 = self.FakeInterface("eth1", "10.3.98.1", vrrp=False)
        eth2 = self.FakeInterface("eth2", "10.64.1.1")
        eth3 = self.FakeInterface("eth3", "10.64.2.1")
        eth4 = self.FakeInterface("eth4", "10.64.3.1")

        one, none = self._collect([eth1, eth2])
        self.assertEqual(one, ["        10.64.1.1/24 brd 10.64.1.255 dev eth2 no_track\n"])
        self.assertEqual(none, [])

        # Whatever the number and the order of the tiers, the advertised
        # address is the same, so both routers keep accepting each other.
        advertised, others = self._collect([eth4, eth1, eth3, eth2])
        self.assertEqual(advertised, one)
        self.assertEqual(others, ["        10.64.3.1/24 brd 10.64.3.255 dev eth4 no_track\n",
                                  "        10.64.2.1/24 brd 10.64.2.255 dev eth3 no_track\n"])

    def test_removed_addresses_are_left_out(self):
        eth2 = self.FakeInterface("eth2", "10.64.1.1")
        eth3 = self.FakeInterface("eth3", "10.64.2.1", added=False)
        advertised, others = self._collect([eth2, eth3])
        self.assertEqual(len(advertised), 1)
        self.assertEqual(others, [])

    @mock.patch("cs.CsRedundant.CsHelper")
    @mock.patch("cs.CsRedundant.CsDevice")
    def test_does_not_wait_for_devices_of_removed_networks(self, device, helper):
        csconfig = CsConfig()
        csconfig.cl = self.cmdline
        csconfig.set_address()
        csredundant = CsRedundant(csconfig)
        interfaces = [self.FakeInterface("eth2", "10.64.1.1"),
                      self.FakeInterface("eth3", "10.64.2.1", added=False)]
        csredundant.address.get_interfaces = lambda: interfaces
        csredundant.address.get_guest_if = lambda: interfaces[0]
        device.return_value.waitfordevice.return_value = False

        csredundant._redundant_on()

        self.assertEqual([call.args[0] for call in device.call_args_list], ["eth2"])


class TestMoveAdvertisements(unittest.TestCase):
    """
    The advertisements run over the first tier. When that one is removed, the
    primary must move them to another tier without giving up its role.
    """

    TEMPLATE = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                            "../debian/opt/cloud/templates/keepalived.conf.templ")

    def setUp(self):
        merge.DataBag.DPATH = "."
        self.dir = tempfile.mkdtemp()
        self.conf = os.path.join(self.dir, "keepalived.conf")
        self.conntrackd_conf = os.path.join(self.dir, "conntrackd.conf")
        self.reloads = []
        self.services = []
        self.running = True
        self.primary = True
        self.primary_now = None
        self.moves = True
        self.moved = os.path.join(self.dir, "keepalived.moved")
        self.paused = os.path.join(self.dir, "keepalived.paused")

    def tearDown(self):
        shutil.rmtree(self.dir)

    def _service(self, name, action):
        self.services.append((name, action))
        if name == "keepalived":
            with open(self.conf) as conf:
                self.reloads.append(conf.read())
            if self.moves and "state MASTER" in self.reloads[-1]:
                open(self.moved, "w").close()

    def _execute(self, command):
        if command.startswith("ip link show"):
            return ["state UP"]
        return []

    def _configure(self, device, ip, gateway):
        cmdline = mock.Mock()
        cmdline.is_redundant.return_value = True
        cmdline.is_primary.return_value = self.primary
        cmdline.get_name.return_value = "r-1-VM"
        cmdline.get_advert_int.return_value = 1
        cmdline.get_router_password.return_value = "x" * 8
        csconfig = CsConfig()
        csconfig.set_address()
        guest = TestCsRedundant.FakeInterface(device, gateway)
        guest.get_ip = lambda: ip
        control = mock.Mock()
        control.get_ip.return_value = "169.254.1.1"
        with mock.patch.object(CsConfig, "cl", cmdline), \
                mock.patch("cs.CsRedundant.CsHelper") as helper, \
                mock.patch("cs.CsRedundant.CsDevice"), \
                mock.patch("cs.CsRedundant.CsProcess") as process, \
                mock.patch("cs.CsRedundant.sleep"), \
                mock.patch.object(CsRedundant, "_is_primary_now",
                                  return_value=self.primary if self.primary_now is None else self.primary_now), \
                mock.patch.object(CsRedundant, "KEEPALIVED_MOVED", self.moved), \
                mock.patch.object(CsRedundant, "KEEPALIVED_PAUSED", self.paused), \
                mock.patch.object(CsRedundant, "KEEPALIVED_CONF", self.conf), \
                mock.patch.object(CsRedundant, "CONNTRACKD_CONF", self.conntrackd_conf), \
                mock.patch.object(CsRedundant, "CS_TEMPLATES_DIR", self.dir):
            helper.service.side_effect = self._service
            helper.execute.side_effect = self._execute

            def copy_if_needed(src, dest):
                if dest == self.conf and not os.path.exists(dest):
                    shutil.copy(self.TEMPLATE, dest)
            helper.copy_if_needed.side_effect = copy_if_needed
            helper.rm.side_effect = lambda name: os.path.exists(name) and os.remove(name)
            process.return_value.find.return_value = self.running
            real_open = open
            system_files = ("/etc/cron.d/heartbeat", "/opt/cloud/bin/checkrouter.sh")

            def open_in_test_dir(name, *args, **kwargs):
                if name in system_files:
                    name = os.path.join(self.dir, os.path.basename(name))
                return real_open(name, *args, **kwargs)
            with mock.patch("builtins.open", side_effect=open_in_test_dir):
                csredundant = CsRedundant(csconfig)
                csredundant.address.get_interfaces = lambda: [guest]
                csredundant.address.get_guest_if = lambda: guest
                csredundant.address.get_control_if = lambda: control
                csredundant._redundant_on()

    def _actions(self):
        return [action for name, action in self.services if name == "keepalived"]

    def _boot(self):
        self.running = False
        self._configure("eth2", "10.64.1.5", "10.64.1.1")
        self.running = True
        self.assertEqual(self._actions(), ["restart"])
        self.services.clear()
        self.reloads.clear()

    def test_primary_moves_without_giving_up_its_role(self):
        self._boot()
        self._configure("eth3", "10.64.2.5", "10.64.2.1")

        self.assertEqual(self._actions(), ["reload", "reload"])
        takeover, final = self.reloads
        # keepalived starts a new instance on another interface. This one is
        # primary at once and only reports that, instead of setting the router
        # up as primary again. Losing the role is handled as always.
        self.assertIn("interface eth3", takeover)
        self.assertIn("state MASTER", takeover)
        self.assertIn("priority 255", takeover)
        self.assertNotIn("nopreempt", takeover)
        self.assertIn('notify_master "/usr/bin/touch %s"' % self.moved, takeover)
        self.assertIn("configure_router.py --backup", takeover)
        self.assertIn("configure_router.py --fault", takeover)
        self.assertNotIn("configure_router.py --primary", takeover)
        # Then the normal configuration of the same instance
        self.assertIn("interface eth3", final)
        self.assertIn("state BACKUP", final)
        self.assertIn("nopreempt", final)
        self.assertNotIn("priority", final)
        self.assertEqual(final.count("notify_"), 3)
        self.assertEqual(open(self.conf).read(), final)

    def test_keepalived_restarts_when_the_new_instance_does_not_become_primary(self):
        self._boot()
        self.moves = False
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        self.assertEqual(self._actions(), ["reload", "restart"])
        self.assertIn("nopreempt", self.reloads[-1])
        self.assertIn("configure_router.py --primary", self.reloads[-1])

    def test_report_of_an_earlier_move_is_not_used(self):
        self._boot()
        open(self.moved, "w").close()
        self.moves = False
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        self.assertEqual(self._actions(), ["reload", "restart"])

    def test_router_that_lost_its_role_meanwhile_restarts(self):
        self._boot()
        self.primary_now = False
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        self.assertEqual(self._actions(), ["restart"])

    def test_configuration_of_an_older_version_restarts(self):
        # Its keepalived chose the source address by itself and has stepped
        # down when the address was deleted
        self._boot()
        with open(self.conf) as conf:
            lines = [line for line in conf if "mcast_src_ip" not in line]
        with open(self.conf, "w") as conf:
            conf.writelines(lines)
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        self.assertEqual(self._actions(), ["restart"])
        self.assertIn("mcast_src_ip 10.64.2.5", self.reloads[-1])

    def test_configuration_left_by_an_interrupted_move_is_replaced(self):
        self._boot()
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        with open(self.conf, "w") as f:
            f.write(self.reloads[0])
        self.services.clear()
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        self.assertIn("nopreempt", open(self.conf).read())
        self.assertEqual(open(self.conf).read().count("notify_"), 3)

    def _backup_paused_by_the_management_server(self):
        self.primary = False
        self._boot()
        self.running = False
        open(self.paused, "w").close()

    def test_paused_keepalived_is_not_started_by_a_change_of_something_else(self):
        self._backup_paused_by_the_management_server()
        self._configure("eth2", "10.64.1.5", "10.64.1.1")
        self.assertEqual(self._actions(), [])
        self.assertTrue(os.path.exists(self.paused))

    def test_paused_keepalived_starts_when_the_tiers_of_the_router_change(self):
        self._backup_paused_by_the_management_server()
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        self.assertEqual(self._actions(), ["restart"])
        self.assertFalse(os.path.exists(self.paused))

    def test_backup_restarts(self):
        self._boot()
        self.primary = False
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        self.assertEqual(self._actions(), ["restart"])

    def test_primary_starts_keepalived_when_it_does_not_run(self):
        self._boot()
        self.running = False
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        self.assertEqual(self._actions(), ["restart"])

    def test_losing_the_address_of_the_removed_tier_is_no_fault(self):
        self._boot()
        self._configure("eth3", "10.64.2.5", "10.64.2.1")
        final = self.reloads[-1]
        self.assertEqual(final.count("mcast_src_ip"), 1)
        self.assertIn("    interface eth3\n    mcast_src_ip 10.64.2.5\n", final)
        self.assertIn("10.64.2.1/24 brd 10.64.2.255 dev eth3 no_track", final)

    def test_unchanged_configuration_is_left_alone(self):
        self._boot()
        self._configure("eth2", "10.64.1.5", "10.64.1.1")
        self.assertEqual(self._actions(), [])


class TestBackupAsksForConnections(unittest.TestCase):
    """
    Restarting conntrackd empties its list of the connections of the primary
    router. Without that list they do not survive a failover.
    """

    def _set_backup(self, restart_conntrackd):
        merge.DataBag.DPATH = "."
        cmdline = mock.Mock()
        cmdline.is_redundant.return_value = True
        csconfig = CsConfig()
        csconfig.set_address()
        with mock.patch.object(CsConfig, "cl", cmdline), \
                mock.patch("cs.CsRedundant.CsHelper") as helper, \
                mock.patch.object(CsRedundant, "set_lock"), \
                mock.patch.object(CsRedundant, "release_lock"):
            csredundant = CsRedundant(csconfig)
            csredundant.address.get_interfaces = lambda: []
            csredundant.set_backup(restart_conntrackd)
            return helper.mock_calls

    def test_backup_asks_after_restarting_conntrackd(self):
        calls = self._set_backup(True)
        restart = calls.index(mock.call.service("conntrackd", "restart"))
        request = calls.index(mock.call.execute("/usr/sbin/conntrackd -C /etc/conntrackd/conntrackd.conf -n"))
        self.assertLess(restart, request)

    def test_stopped_conntrackd_is_not_asked(self):
        calls = self._set_backup(False)
        self.assertNotIn(mock.call.execute("/usr/sbin/conntrackd -C /etc/conntrackd/conntrackd.conf -n"), calls)
        self.assertIn(mock.call.service("conntrackd", "stop"), calls)


class TestManageService(unittest.TestCase):
    """
    The management server stops keepalived on the backup router before it changes
    the tiers. It may not know yet that the backup has just taken over.
    """

    SCRIPT = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                          "../debian/opt/cloud/bin/manage_service.sh")

    def _run(self, status, *args, paused=False):
        with tempfile.TemporaryDirectory() as directory:
            flag = os.path.join(directory, "keepalived.paused")
            with open(self.SCRIPT) as f:
                script = f.read()
            self.assertEqual(script.count(CsRedundant.KEEPALIVED_PAUSED), 1)
            with open(os.path.join(directory, "manage_service.sh"), "w") as f:
                f.write(script.replace(CsRedundant.KEEPALIVED_PAUSED, flag))
            if paused:
                open(flag, "w").close()
            for name, body in (("checkrouter.sh", 'echo "Status: %s"' % status), ("systemctl", 'echo "systemctl $*"')):
                path = os.path.join(directory, name)
                with open(path, "w") as f:
                    f.write("#!/bin/bash\n%s\n" % body)
                os.chmod(path, 0o755)
            env = dict(os.environ, PATH=directory + ":" + os.environ["PATH"])
            result = subprocess.run(["bash", os.path.join(directory, "manage_service.sh")] + list(args),
                                    env=env, capture_output=True, text=True)
            self.paused = os.path.exists(flag)
            return result.returncode, result.stdout.strip()

    def test_primary_keeps_keepalived_running(self):
        code, output = self._run("PRIMARY", "stop", "keepalived")
        self.assertNotEqual(code, 0)
        self.assertNotIn("systemctl", output)
        self.assertFalse(self.paused)

    def test_stopped_keepalived_stays_paused_until_it_is_started(self):
        self.assertEqual(self._run("BACKUP", "stop", "keepalived"), (0, "systemctl stop keepalived"))
        self.assertTrue(self.paused)
        self.assertEqual(self._run("FAULT", "start", "keepalived", paused=True), (0, "systemctl start keepalived"))
        self.assertFalse(self.paused)
        self._run("BACKUP", "stop", "dnsmasq")
        self.assertFalse(self.paused)

    def test_everything_else_reaches_systemctl(self):
        self.assertEqual(self._run("BACKUP", "stop", "keepalived"), (0, "systemctl stop keepalived"))
        self.assertEqual(self._run("FAULT", "stop", "keepalived"), (0, "systemctl stop keepalived"))
        self.assertEqual(self._run("PRIMARY", "start", "keepalived"), (0, "systemctl start keepalived"))
        self.assertEqual(self._run("PRIMARY", "stop", "dnsmasq"), (0, "systemctl stop dnsmasq"))


class TestVrCfgConntrackFlush(unittest.TestCase):
    """
    vr_cfg.sh may drop the tracked connections while the router boots only
    """

    SCRIPT = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                          "../debian/opt/cloud/bin/vr_cfg.sh")

    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.calls = os.path.join(self.dir, "calls")
        for name in ("conntrackd", "logger", "mv"):
            path = os.path.join(self.dir, name)
            with open(path, "w") as f:
                f.write('#!/bin/bash\necho "%s $*" >> %s\n' % (name, self.calls))
            os.chmod(path, 0o755)

    def tearDown(self):
        shutil.rmtree(self.dir)

    def _flushed(self, uptime):
        cfg = os.path.join(self.dir, "VR.cfg")
        with open(cfg, "w") as f:
            f.write("<version>\n1.0\n</version>\n")
        uptime_file = os.path.join(self.dir, "uptime")
        with open(uptime_file, "w") as f:
            f.write("%s 12.00\n" % uptime)
        env = dict(os.environ, PATH=self.dir + ":" + os.environ["PATH"], UPTIME_FILE=uptime_file)
        subprocess.run(["bash", self.SCRIPT, "-c", cfg], env=env, check=True)
        with open(self.calls) as f:
            return "conntrackd -F" in f.read()

    def test_flushes_while_booting(self):
        self.assertTrue(self._flushed("35.17"))

    def test_keeps_connections_of_a_running_router(self):
        self.assertFalse(self._flushed("86400.05"))


if __name__ == '__main__':
    unittest.main()
