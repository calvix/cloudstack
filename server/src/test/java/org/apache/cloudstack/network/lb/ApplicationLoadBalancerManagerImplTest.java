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

package org.apache.cloudstack.network.lb;

import java.util.List;

import org.apache.cloudstack.lb.ApplicationLoadBalancerRuleVO;
import org.apache.cloudstack.lb.dao.ApplicationLoadBalancerRuleDao;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import com.cloud.exception.NetworkRuleConflictException;
import com.cloud.network.rules.FirewallRule.State;
import com.cloud.utils.net.Ip;

@RunWith(MockitoJUnitRunner.class)
public class ApplicationLoadBalancerManagerImplTest {

    // Above 127, so that two Long objects holding it are not the same object.
    private static final long NETWORK_ID = 3000L;

    @Mock
    private ApplicationLoadBalancerRuleDao _lbDao;
    @InjectMocks
    private ApplicationLoadBalancerManagerImpl applicationLoadBalancerManagerImpl;

    private final Ip sourceIp = new Ip("10.1.1.10");

    private ApplicationLoadBalancerRuleVO mockRule(long id, long networkId, int sourcePort) {
        ApplicationLoadBalancerRuleVO rule = Mockito.mock(ApplicationLoadBalancerRuleVO.class);
        Mockito.lenient().when(rule.getId()).thenReturn(id);
        Mockito.lenient().when(rule.getNetworkId()).thenReturn(Long.valueOf(networkId));
        Mockito.lenient().when(rule.getState()).thenReturn(State.Active);
        Mockito.lenient().when(rule.getSourceIp()).thenReturn(sourceIp);
        Mockito.lenient().when(rule.getSourceIpNetworkId()).thenReturn(Long.valueOf(NETWORK_ID));
        Mockito.lenient().when(rule.getSourcePortStart()).thenReturn(sourcePort);
        Mockito.lenient().when(rule.getSourcePortEnd()).thenReturn(sourcePort);
        return rule;
    }

    @Test
    public void detectInternalLbRulesConflictTestSecondRuleOnTheSameAddressAndNetworkIsAllowed() throws NetworkRuleConflictException {
        ApplicationLoadBalancerRuleVO existingRule = mockRule(1L, NETWORK_ID, 80);
        ApplicationLoadBalancerRuleVO newRule = mockRule(2L, NETWORK_ID, 443);
        Mockito.when(_lbDao.listBySourceIpAndNotRevoked(sourceIp, NETWORK_ID)).thenReturn(List.of(existingRule, newRule));

        applicationLoadBalancerManagerImpl.detectInternalLbRulesConflict(newRule);
    }

    @Test(expected = NetworkRuleConflictException.class)
    public void detectInternalLbRulesConflictTestRuleOfAnotherNetworkOnTheSameAddressIsRefused() throws NetworkRuleConflictException {
        ApplicationLoadBalancerRuleVO existingRule = mockRule(1L, NETWORK_ID + 1, 80);
        ApplicationLoadBalancerRuleVO newRule = mockRule(2L, NETWORK_ID, 443);
        Mockito.when(_lbDao.listBySourceIpAndNotRevoked(sourceIp, NETWORK_ID)).thenReturn(List.of(existingRule, newRule));

        applicationLoadBalancerManagerImpl.detectInternalLbRulesConflict(newRule);
    }

    @Test(expected = NetworkRuleConflictException.class)
    public void detectInternalLbRulesConflictTestOverlappingPortOnTheSameAddressIsRefused() throws NetworkRuleConflictException {
        ApplicationLoadBalancerRuleVO existingRule = mockRule(1L, NETWORK_ID, 80);
        ApplicationLoadBalancerRuleVO newRule = mockRule(2L, NETWORK_ID, 80);
        Mockito.when(_lbDao.listBySourceIpAndNotRevoked(sourceIp, NETWORK_ID)).thenReturn(List.of(existingRule, newRule));

        applicationLoadBalancerManagerImpl.detectInternalLbRulesConflict(newRule);
    }
}
