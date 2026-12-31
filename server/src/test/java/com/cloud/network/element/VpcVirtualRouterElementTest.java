// Licensed to the Apache Software Foundation (ASF) under one
// or more contributor license agreements.  See the NOTICE file
// distributed with this work for additional information
// regarding copyright ownership.  The ASF licenses this file
// to you under the Apache License, Version 2.0 (the
// "License"); you may not use this file except in compliance
// with the License.  You may obtain a copy of the License at
//
//   http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing,
// software distributed under the License is distributed on an
// "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
// KIND, either express or implied.  See the License for the
// specific language governing permissions and limitations
// under the License.
package com.cloud.network.element;

import com.cloud.dc.DataCenterVO;
import com.cloud.dc.dao.DataCenterDao;
import com.cloud.exception.ResourceUnavailableException;
import com.cloud.network.Network;
import com.cloud.network.NetworkModel;
import com.cloud.network.RemoteAccessVpn;
import com.cloud.network.VpnUser;
import com.cloud.network.router.VirtualRouter.RedundantState;
import com.cloud.network.router.VpcVirtualNetworkApplianceManager;
import com.cloud.network.router.VpcVirtualNetworkApplianceManagerImpl;
import com.cloud.network.vpc.Vpc;
import com.cloud.network.vpc.VpcManager;
import com.cloud.network.vpc.dao.VpcDao;
import com.cloud.utils.db.EntityManager;
import com.cloud.vm.DomainRouterVO;
import com.cloud.vm.dao.DomainRouterDao;
import org.apache.cloudstack.network.topology.AdvancedNetworkTopology;
import org.apache.cloudstack.network.topology.BasicNetworkTopology;
import org.apache.cloudstack.network.topology.NetworkTopologyContext;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class VpcVirtualRouterElementTest {
    @Mock
    DataCenterDao _dcDao;
    @Mock
    private DomainRouterDao _routerDao;
    @Mock
    VpcDao _vpcDao;

    @Mock
    EntityManager _entityMgr;

    @Mock
    NetworkModel _networkMdl;

    @Mock
    VpcManager _vpcMgr;

    @Mock
    NetworkTopologyContext networkTopologyContext;

    @InjectMocks
    VpcVirtualNetworkApplianceManagerImpl _vpcRouterMgr;

    @InjectMocks
    VpcVirtualRouterElement vpcVirtualRouterElement;


    @Test
    public void testApplyVpnUsers() {
        vpcVirtualRouterElement._vpcRouterMgr = _vpcRouterMgr;

        final AdvancedNetworkTopology advancedNetworkTopology = Mockito.mock(AdvancedNetworkTopology.class);
        final BasicNetworkTopology basicNetworkTopology = Mockito.mock(BasicNetworkTopology.class);

        networkTopologyContext.setAdvancedNetworkTopology(advancedNetworkTopology);
        networkTopologyContext.setBasicNetworkTopology(basicNetworkTopology);
        networkTopologyContext.init();

        final Vpc vpc = Mockito.mock(Vpc.class);
        final DataCenterVO dataCenterVO = Mockito.mock(DataCenterVO.class);
        final RemoteAccessVpn remoteAccessVpn = Mockito.mock(RemoteAccessVpn.class);
        final DomainRouterVO domainRouterVO1 = Mockito.mock(DomainRouterVO.class);
        final DomainRouterVO domainRouterVO2 = Mockito.mock(DomainRouterVO.class);
        final VpnUser vpnUser1 = Mockito.mock(VpnUser.class);
        final VpnUser vpnUser2 = Mockito.mock(VpnUser.class);

        final List<VpnUser> users = new ArrayList<VpnUser>();
        users.add(vpnUser1);
        users.add(vpnUser2);

        final List<DomainRouterVO> routers = new ArrayList<DomainRouterVO>();
        routers.add(domainRouterVO1);
        routers.add(domainRouterVO2);

        final Long vpcId = new Long(1l);
        final Long zoneId = new Long(1l);

        when(remoteAccessVpn.getVpcId()).thenReturn(vpcId);
        when(_vpcRouterMgr.getVpcRouters(vpcId)).thenReturn(routers);
        when(_entityMgr.findById(Vpc.class, vpcId)).thenReturn(vpc);
        when(vpc.getZoneId()).thenReturn(zoneId);
        when(_dcDao.findById(zoneId)).thenReturn(dataCenterVO);
        when(networkTopologyContext.retrieveNetworkTopology(dataCenterVO)).thenReturn(advancedNetworkTopology);

        try {
            when(advancedNetworkTopology.applyVpnUsers(remoteAccessVpn, users, domainRouterVO1)).thenReturn(new String[]{"user1", "user2"});
            when(advancedNetworkTopology.applyVpnUsers(remoteAccessVpn, users, domainRouterVO2)).thenReturn(new String[]{"user3", "user4"});
        } catch (final ResourceUnavailableException e) {
            fail(e.getMessage());
        }

        try {
            final String [] results = vpcVirtualRouterElement.applyVpnUsers(remoteAccessVpn, users);

            assertNotNull(results);
            assertEquals(results[0], "user1");
            assertEquals(results[1], "user2");
            assertEquals(results[2], "user3");
            assertEquals(results[3], "user4");
        } catch (final ResourceUnavailableException e) {
            fail(e.getMessage());
        }

        verify(remoteAccessVpn, times(1)).getVpcId();
        verify(vpc, times(1)).getZoneId();
        verify(_dcDao, times(1)).findById(zoneId);
        verify(networkTopologyContext, times(1)).retrieveNetworkTopology(dataCenterVO);
    }

    @Test
    public void testApplyVpnUsersException1() {
        vpcVirtualRouterElement._vpcRouterMgr = _vpcRouterMgr;

        final AdvancedNetworkTopology advancedNetworkTopology = Mockito.mock(AdvancedNetworkTopology.class);
        final BasicNetworkTopology basicNetworkTopology = Mockito.mock(BasicNetworkTopology.class);

        networkTopologyContext.setAdvancedNetworkTopology(advancedNetworkTopology);
        networkTopologyContext.setBasicNetworkTopology(basicNetworkTopology);
        networkTopologyContext.init();

        final RemoteAccessVpn remoteAccessVpn = Mockito.mock(RemoteAccessVpn.class);
        final List<VpnUser> users = new ArrayList<VpnUser>();

        when(remoteAccessVpn.getVpcId()).thenReturn(null);

        try {
            final String [] results = vpcVirtualRouterElement.applyVpnUsers(remoteAccessVpn, users);
            assertNull(results);
        } catch (final ResourceUnavailableException e) {
            fail(e.getMessage());
        }

        verify(remoteAccessVpn, times(1)).getVpcId();
    }

    @Test
    public void testApplyVpnUsersException2() {
        vpcVirtualRouterElement._vpcRouterMgr = _vpcRouterMgr;

        final AdvancedNetworkTopology advancedNetworkTopology = Mockito.mock(AdvancedNetworkTopology.class);
        final BasicNetworkTopology basicNetworkTopology = Mockito.mock(BasicNetworkTopology.class);

        networkTopologyContext.setAdvancedNetworkTopology(advancedNetworkTopology);
        networkTopologyContext.setBasicNetworkTopology(basicNetworkTopology);
        networkTopologyContext.init();

        final RemoteAccessVpn remoteAccessVpn = Mockito.mock(RemoteAccessVpn.class);

        final List<VpnUser> users = new ArrayList<VpnUser>();

        final Long vpcId = new Long(1l);

        when(remoteAccessVpn.getVpcId()).thenReturn(vpcId);
        when(_vpcRouterMgr.getVpcRouters(vpcId)).thenReturn(null);

        try {
            final String [] results = vpcVirtualRouterElement.applyVpnUsers(remoteAccessVpn, users);

            assertNull(results);
        } catch (final ResourceUnavailableException e) {
            fail(e.getMessage());
        }

        verify(remoteAccessVpn, times(1)).getVpcId();
    }

    @Test
    public void testCanHandleFirewallUsesVpcCapability() {
        final Network network = Mockito.mock(Network.class);

        when(_networkMdl.getPhysicalNetworkId(network)).thenReturn(1L);
        when(network.getId()).thenReturn(200L);
        when(network.getVpcId()).thenReturn(100L);
        when(_networkMdl.isProviderEnabledInPhysicalNetwork(1L, Network.Provider.VPCVirtualRouter.getName())).thenReturn(true);
        when(_networkMdl.isProviderSupportServiceInNetwork(200L, Network.Service.Firewall, Network.Provider.VPCVirtualRouter)).thenReturn(true);

        assertTrue(vpcVirtualRouterElement.canHandle(network, Network.Service.Firewall));
        verify(_networkMdl).isProviderSupportServiceInNetwork(200L, Network.Service.Firewall, Network.Provider.VPCVirtualRouter);
        verify(_vpcMgr, never()).isProviderSupportServiceInVpc(100L, Network.Service.Firewall, Network.Provider.VPCVirtualRouter);
    }

    private DomainRouterVO mockRouter(final long id, final RedundantState state) {
        final DomainRouterVO router = Mockito.mock(DomainRouterVO.class);
        when(router.getId()).thenReturn(id);
        when(router.getRedundantState()).thenReturn(state);
        return router;
    }

    private Network mockTierWithRouters(final DomainRouterVO... routers) {
        final Network tier = Mockito.mock(Network.class);
        when(tier.getId()).thenReturn(5L);
        when(tier.getVpcId()).thenReturn(1L);
        when(_routerDao.listByVpcId(1L)).thenReturn(Arrays.asList(routers));
        when(_networkMdl.isVmPartOfNetwork(Mockito.anyLong(), Mockito.eq(5L))).thenReturn(true);
        vpcVirtualRouterElement._vpcRouterMgr = Mockito.mock(VpcVirtualNetworkApplianceManager.class);
        return tier;
    }

    @Test
    public void testDestroyRemovesTierFromBackupRouterLastWithKeepalivedStopped() throws Exception {
        final DomainRouterVO backup = mockRouter(10L, RedundantState.BACKUP);
        final DomainRouterVO primary = mockRouter(11L, RedundantState.PRIMARY);
        final Network tier = mockTierWithRouters(backup, primary);
        final VpcVirtualNetworkApplianceManager routerMgr = vpcVirtualRouterElement._vpcRouterMgr;
        when(routerMgr.stopKeepAlivedOnRouter(backup, tier)).thenReturn(true);
        when(routerMgr.removeVpcRouterFromGuestNetwork(Mockito.any(), Mockito.eq(tier))).thenReturn(true);

        assertTrue(vpcVirtualRouterElement.destroy(tier, null));

        final InOrder order = Mockito.inOrder(routerMgr);
        order.verify(routerMgr).stopKeepAlivedOnRouter(backup, tier);
        order.verify(routerMgr).removeVpcRouterFromGuestNetwork(primary, tier);
        order.verify(routerMgr).removeVpcRouterFromGuestNetwork(backup, tier);
        verify(routerMgr, never()).stopKeepAlivedOnRouter(primary, tier);
        verify(routerMgr, never()).startKeepAlivedOnRouter(Mockito.any(), Mockito.any());
    }

    @Test
    public void testDestroyStartsKeepalivedAgainWhenTheTierCannotBeRemoved() throws Exception {
        final DomainRouterVO backup = mockRouter(10L, RedundantState.BACKUP);
        final DomainRouterVO primary = mockRouter(11L, RedundantState.PRIMARY);
        final Network tier = mockTierWithRouters(backup, primary);
        final VpcVirtualNetworkApplianceManager routerMgr = vpcVirtualRouterElement._vpcRouterMgr;
        when(routerMgr.stopKeepAlivedOnRouter(backup, tier)).thenReturn(true);
        when(routerMgr.removeVpcRouterFromGuestNetwork(primary, tier)).thenReturn(false);

        assertFalse(vpcVirtualRouterElement.destroy(tier, null));

        verify(routerMgr).startKeepAlivedOnRouter(backup, tier);
        verify(routerMgr, never()).removeVpcRouterFromGuestNetwork(backup, tier);
    }

    @Test
    public void testDestroyStartsKeepalivedAgainWhenRemovalThrows() throws Exception {
        final DomainRouterVO backup = mockRouter(10L, RedundantState.BACKUP);
        final DomainRouterVO primary = mockRouter(11L, RedundantState.PRIMARY);
        final Network tier = mockTierWithRouters(backup, primary);
        final VpcVirtualNetworkApplianceManager routerMgr = vpcVirtualRouterElement._vpcRouterMgr;
        when(routerMgr.stopKeepAlivedOnRouter(backup, tier)).thenReturn(true);
        when(routerMgr.removeVpcRouterFromGuestNetwork(primary, tier))
                .thenThrow(new ResourceUnavailableException("", Network.class, 5L));

        assertThrows(ResourceUnavailableException.class, () -> vpcVirtualRouterElement.destroy(tier, null));

        verify(routerMgr).startKeepAlivedOnRouter(backup, tier);
    }

    @Test
    public void testDestroyKeepsKeepalivedRunningWithoutAPrimaryRouter() throws Exception {
        final DomainRouterVO first = mockRouter(10L, RedundantState.BACKUP);
        final DomainRouterVO second = mockRouter(11L, RedundantState.UNKNOWN);
        final Network tier = mockTierWithRouters(first, second);
        final VpcVirtualNetworkApplianceManager routerMgr = vpcVirtualRouterElement._vpcRouterMgr;
        when(routerMgr.removeVpcRouterFromGuestNetwork(Mockito.any(), Mockito.eq(tier))).thenReturn(true);

        assertTrue(vpcVirtualRouterElement.destroy(tier, null));

        verify(routerMgr, never()).stopKeepAlivedOnRouter(Mockito.any(), Mockito.any());
        verify(routerMgr).removeVpcRouterFromGuestNetwork(first, tier);
        verify(routerMgr).removeVpcRouterFromGuestNetwork(second, tier);
    }

    @Test
    public void testDestroyTreatsEveryRouterBesideThePrimaryOneAsBackup() throws Exception {
        // The health check reports FAULT while keepalived is stopped, e.g. by the previous change of the tiers
        final DomainRouterVO other = mockRouter(10L, RedundantState.FAULT);
        final DomainRouterVO primary = mockRouter(11L, RedundantState.PRIMARY);
        final Network tier = mockTierWithRouters(other, primary);
        final VpcVirtualNetworkApplianceManager routerMgr = vpcVirtualRouterElement._vpcRouterMgr;
        when(routerMgr.stopKeepAlivedOnRouter(other, tier)).thenReturn(true);
        when(routerMgr.removeVpcRouterFromGuestNetwork(Mockito.any(), Mockito.eq(tier))).thenReturn(true);

        assertTrue(vpcVirtualRouterElement.destroy(tier, null));

        final InOrder order = Mockito.inOrder(routerMgr);
        order.verify(routerMgr).stopKeepAlivedOnRouter(other, tier);
        order.verify(routerMgr).removeVpcRouterFromGuestNetwork(primary, tier);
        order.verify(routerMgr).removeVpcRouterFromGuestNetwork(other, tier);
    }

    private List<Long> configureNewTier(final DomainRouterVO... routers) throws Exception {
        final Network tier = mockTierWithRouters(routers);
        when(_networkMdl.isVmPartOfNetwork(Mockito.anyLong(), Mockito.eq(5L))).thenReturn(false);
        final List<Long> configured = new ArrayList<>();
        final VpcVirtualRouterElement element = Mockito.spy(vpcVirtualRouterElement);
        Mockito.doAnswer(call -> configured.add(((DomainRouterVO)call.getArgument(1)).getId()))
                .when(element).configureGuestNetworkForRouter(Mockito.eq(tier), Mockito.any());
        element.configureGuestNetwork(tier, Arrays.asList(routers));
        return configured;
    }

    @Test
    public void testNewTierIsConfiguredOnThePrimaryRouterFirst() throws Exception {
        final DomainRouterVO other = mockRouter(10L, RedundantState.FAULT);
        final DomainRouterVO primary = mockRouter(11L, RedundantState.PRIMARY);

        assertEquals(Arrays.asList(11L, 10L), configureNewTier(other, primary));

        verify(vpcVirtualRouterElement._vpcRouterMgr).stopKeepAlivedOnRouter(Mockito.eq(other), Mockito.any());
        verify(vpcVirtualRouterElement._vpcRouterMgr, never()).stopKeepAlivedOnRouter(Mockito.eq(primary), Mockito.any());
    }

    @Test
    public void testNewTierWithoutAPrimaryRouterStopsKeepalivedOnBackupRoutersOnly() throws Exception {
        final DomainRouterVO backup = mockRouter(10L, RedundantState.BACKUP);
        final DomainRouterVO unknown = mockRouter(11L, RedundantState.UNKNOWN);

        assertEquals(Arrays.asList(11L, 10L), configureNewTier(backup, unknown));

        verify(vpcVirtualRouterElement._vpcRouterMgr).stopKeepAlivedOnRouter(Mockito.eq(backup), Mockito.any());
        verify(vpcVirtualRouterElement._vpcRouterMgr, never()).stopKeepAlivedOnRouter(Mockito.eq(unknown), Mockito.any());
    }

    @Test
    public void testDestroyChangesNothingWhenTheBackupRouterCannotBeReached() throws Exception {
        // A router that keeps the tier while the other one loses it would elect itself over that tier: two primary routers
        final DomainRouterVO primary = mockRouter(10L, RedundantState.PRIMARY);
        final DomainRouterVO dead = mockRouter(11L, RedundantState.UNKNOWN);
        final Network tier = mockTierWithRouters(primary, dead);
        final VpcVirtualNetworkApplianceManager routerMgr = vpcVirtualRouterElement._vpcRouterMgr;
        when(routerMgr.stopKeepAlivedOnRouter(dead, tier)).thenReturn(false);

        assertFalse(vpcVirtualRouterElement.destroy(tier, null));

        verify(routerMgr, never()).removeVpcRouterFromGuestNetwork(Mockito.any(), Mockito.any());
        verify(routerMgr).startKeepAlivedOnRouter(dead, tier);
    }

    @Test
    public void testDestroyKeepsKeepalivedStoppedWhenOnlyTheBackupRouterFails() throws Exception {
        // Started again, it would advertise over the tier the primary router no longer has and become primary as well
        final DomainRouterVO backup = mockRouter(10L, RedundantState.BACKUP);
        final DomainRouterVO primary = mockRouter(11L, RedundantState.PRIMARY);
        final Network tier = mockTierWithRouters(backup, primary);
        final VpcVirtualNetworkApplianceManager routerMgr = vpcVirtualRouterElement._vpcRouterMgr;
        when(routerMgr.stopKeepAlivedOnRouter(backup, tier)).thenReturn(true);
        when(routerMgr.removeVpcRouterFromGuestNetwork(primary, tier)).thenReturn(true);
        when(routerMgr.removeVpcRouterFromGuestNetwork(backup, tier)).thenReturn(false);

        assertFalse(vpcVirtualRouterElement.destroy(tier, null));

        verify(routerMgr, never()).startKeepAlivedOnRouter(Mockito.any(), Mockito.any());
    }
}
