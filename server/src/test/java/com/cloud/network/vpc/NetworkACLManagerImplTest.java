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

package com.cloud.network.vpc;

import com.cloud.exception.ResourceUnavailableException;
import com.cloud.network.Network;
import com.cloud.network.NetworkModel;
import com.cloud.network.dao.NetworkDao;
import com.cloud.network.dao.NetworkVO;
import com.cloud.offering.NetworkOffering;
import com.cloud.utils.db.EntityManager;
import org.apache.cloudstack.framework.messagebus.MessageBus;
import com.cloud.network.vpc.NetworkACLItem.State;
import com.cloud.utils.exception.CloudRuntimeException;
import java.util.Collections;
import java.util.List;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;

@RunWith(MockitoJUnitRunner.class)
public class NetworkACLManagerImplTest {

    @Spy
    @InjectMocks
    private NetworkACLManagerImpl networkACLManagerImpl;
    @Mock
    private NetworkACLItemDao networkACLItemDaoMock;
    @Mock
    private NetworkModel _ntwkModel;
    @Mock
    private NetworkDao _networkDao;
    @Mock
    private EntityManager _entityMgr;
    @Mock
    private MessageBus _messageBus;

    @Test(expected = CloudRuntimeException.class)
    public void updateNetworkACLItemTestUpdateDoesNotWork() throws ResourceUnavailableException {
        NetworkACLItemVO networkACLItemVOMock = new NetworkACLItemVO();
        networkACLItemVOMock.id = 1L;

        Mockito.doReturn(false).when(networkACLItemDaoMock).update(1L, networkACLItemVOMock);

        networkACLManagerImpl.updateNetworkACLItem(networkACLItemVOMock);
    }

    @Test(expected = CloudRuntimeException.class)
    public void updateNetworkACLItemTestUpdateWorksButApplyDoesNotWork() throws ResourceUnavailableException {
        NetworkACLItemVO networkACLItemVOMock = new NetworkACLItemVO();
        networkACLItemVOMock.id = 1L;
        networkACLItemVOMock.aclId = 2L;

        Mockito.doReturn(true).when(networkACLItemDaoMock).update(1L, networkACLItemVOMock);
        Mockito.doReturn(false).when(networkACLManagerImpl).applyNetworkACL(2L);

        networkACLManagerImpl.updateNetworkACLItem(networkACLItemVOMock);
    }

    @Test
    public void updateNetworkACLItemTestHappyDay() throws ResourceUnavailableException {
        NetworkACLItemVO networkACLItemVOMock = new NetworkACLItemVO();
        networkACLItemVOMock.id = 1L;
        networkACLItemVOMock.aclId = 2L;

        Mockito.doReturn(true).when(networkACLItemDaoMock).update(1L, networkACLItemVOMock);
        Mockito.doReturn(true).when(networkACLManagerImpl).applyNetworkACL(2L);

        NetworkACLItem returnedNetworkAclItem = networkACLManagerImpl.updateNetworkACLItem(networkACLItemVOMock);

        Mockito.verify(networkACLItemDaoMock).update(1L, networkACLItemVOMock);
        Mockito.verify(networkACLManagerImpl).applyNetworkACL(2L);

        Assert.assertEquals(networkACLItemVOMock, returnedNetworkAclItem);
        Assert.assertEquals(State.Add, returnedNetworkAclItem.getState());
    }

    private NetworkVO prepareReplaceNetworkAcl(NetworkACL newAcl, boolean aclAppliedByVpcVirtualRouter, List<NetworkACLItemVO> newAclItems)
            throws ResourceUnavailableException {
        NetworkVO networkMock = Mockito.mock(NetworkVO.class);
        NetworkOffering offeringMock = Mockito.mock(NetworkOffering.class);
        Mockito.when(networkMock.getId()).thenReturn(10L);
        Mockito.when(networkMock.getNetworkOfferingId()).thenReturn(20L);
        Mockito.when(networkMock.getNetworkACLId()).thenReturn(30L);
        Mockito.when(offeringMock.getId()).thenReturn(20L);
        Mockito.when(newAcl.getId()).thenReturn(40L);
        Mockito.when(_entityMgr.findById(NetworkOffering.class, 20L)).thenReturn(offeringMock);
        Mockito.when(_ntwkModel.areServicesSupportedByNetworkOffering(20L, Network.Service.NetworkACL)).thenReturn(true);
        Mockito.when(_ntwkModel.isProviderSupportServiceInNetwork(10L, Network.Service.NetworkACL, Network.Provider.VPCVirtualRouter))
                .thenReturn(aclAppliedByVpcVirtualRouter);
        Mockito.when(networkACLItemDaoMock.listByACL(40L)).thenReturn(newAclItems);
        Mockito.when(_networkDao.update(10L, networkMock)).thenReturn(true);
        Mockito.lenient().doReturn(true).when(networkACLManagerImpl).revokeACLItemsForNetwork(10L);
        Mockito.doReturn(true).when(networkACLManagerImpl).applyACLToNetwork(10L);
        return networkMock;
    }

    @Test
    public void replaceNetworkACLTestVpcVirtualRouterKeepsExistingRulesUntilTheNewListIsApplied() throws ResourceUnavailableException {
        NetworkACL newAcl = Mockito.mock(NetworkACL.class);
        NetworkVO networkMock = prepareReplaceNetworkAcl(newAcl, true, List.of(new NetworkACLItemVO()));

        Assert.assertTrue(networkACLManagerImpl.replaceNetworkACL(newAcl, networkMock));

        Mockito.verify(networkACLManagerImpl, Mockito.never()).revokeACLItemsForNetwork(Mockito.anyLong());
        Mockito.verify(networkMock).setNetworkACLId(40L);
        Mockito.verify(networkACLManagerImpl).applyACLToNetwork(10L);
    }

    @Test
    public void replaceNetworkACLTestVpcVirtualRouterDoesNotRevokeForAnEmptyNewAcl() throws ResourceUnavailableException {
        NetworkACL newAcl = Mockito.mock(NetworkACL.class);
        NetworkVO networkMock = prepareReplaceNetworkAcl(newAcl, true, Collections.emptyList());

        Assert.assertTrue(networkACLManagerImpl.replaceNetworkACL(newAcl, networkMock));

        Mockito.verify(networkACLManagerImpl, Mockito.never()).revokeACLItemsForNetwork(Mockito.anyLong());
        Mockito.verify(networkACLManagerImpl).applyACLToNetwork(10L);
    }

    @Test
    public void replaceNetworkACLTestOtherProviderRevokesExistingRulesForANonEmptyNewAcl() throws ResourceUnavailableException {
        NetworkACL newAcl = Mockito.mock(NetworkACL.class);
        NetworkVO networkMock = prepareReplaceNetworkAcl(newAcl, false, List.of(new NetworkACLItemVO()));

        Assert.assertTrue(networkACLManagerImpl.replaceNetworkACL(newAcl, networkMock));

        Mockito.verify(networkACLManagerImpl).revokeACLItemsForNetwork(10L);
        Mockito.verify(networkACLManagerImpl).applyACLToNetwork(10L);
    }

    @Test
    public void replaceNetworkACLTestOtherProviderDoesNotRevokeForAnEmptyNewAcl() throws ResourceUnavailableException {
        NetworkACL newAcl = Mockito.mock(NetworkACL.class);
        NetworkVO networkMock = prepareReplaceNetworkAcl(newAcl, false, Collections.emptyList());

        Assert.assertTrue(networkACLManagerImpl.replaceNetworkACL(newAcl, networkMock));

        Mockito.verify(networkACLManagerImpl, Mockito.never()).revokeACLItemsForNetwork(Mockito.anyLong());
    }
}
