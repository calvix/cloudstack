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
        self.assertEqual(one, ["        10.64.1.1/24 brd 10.64.1.255 dev eth2\n"])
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
