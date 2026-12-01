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
package com.cloud.dc.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.Collections;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;

import com.cloud.dc.DataCenterVnetVO;
import com.cloud.utils.Pair;
import com.cloud.utils.db.Attribute;
import com.cloud.utils.db.SearchCriteria;

@RunWith(MockitoJUnitRunner.class)
public class DataCenterVnetDaoImplTest {

    @Spy
    DataCenterVnetDaoImpl dao = new DataCenterVnetDaoImpl();

    @Test
    public void findVnetQueriesOnlyTheRequestedVnet() {
        DataCenterVnetVO row = new DataCenterVnetVO("16747459", 1L, 205L);
        doReturn(List.of(row)).when(dao).listBy(any(SearchCriteria.class));

        List<DataCenterVnetVO> found = dao.findVnet(1L, 205L, "16747459");

        assertEquals(List.of(row), found);
        verify(dao, times(1)).listBy(any(SearchCriteria.class));
    }

    @Test
    public void findVnetWithoutPhysicalNetworkIsOneQuery() {
        doReturn(Collections.emptyList()).when(dao).listBy(any(SearchCriteria.class));

        assertTrue(dao.findVnet(1L, "100").isEmpty());
        verify(dao, times(1)).listBy(any(SearchCriteria.class));
    }

    @Test
    public void findVnetRangeIsLookedUpInBatches() {
        doReturn(Collections.emptyList()).when(dao).listBy(any(SearchCriteria.class));

        dao.findVnet(1L, 205L, "1-2500"); // 2500 vnets: batches of 1000, 1000, 500

        verify(dao, times(3)).listBy(any(SearchCriteria.class));
    }

    @Test
    public void findVnetWithNothingToSearchDoesNotQuery() {
        assertTrue(dao.findVnet(1L, 205L, "").isEmpty());
        verify(dao, never()).listBy(any(SearchCriteria.class));
    }

    private SearchCriteria<DataCenterVnetVO> captureSearch() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<SearchCriteria<DataCenterVnetVO>> captor = ArgumentCaptor.forClass(SearchCriteria.class);
        verify(dao).listBy(captor.capture());
        return captor.getValue();
    }

    @Test
    public void findVnetSearchesByVnetZoneAndPhysicalNetwork() {
        doReturn(Collections.emptyList()).when(dao).listBy(any(SearchCriteria.class));

        dao.findVnet(1L, 205L, "100-101");

        SearchCriteria<DataCenterVnetVO> sc = captureSearch();
        String where = sc.getWhereClause();
        assertTrue(where, where.contains("vnet IN (?,?)"));
        assertTrue(where, where.contains("data_center_id"));
        assertTrue(where, where.contains("physical_network_id"));
        List<Pair<Attribute, Object>> values = sc.getValues();
        // the vnet column is a varchar: a number here would keep MySQL from using the index
        assertEquals("100", values.get(0).second());
        assertEquals("101", values.get(1).second());
        assertEquals(4, values.size());
    }

    @Test
    public void findVnetWithoutPhysicalNetworkSearchesTheWholeZone() {
        doReturn(Collections.emptyList()).when(dao).listBy(any(SearchCriteria.class));

        dao.findVnet(1L, "100");

        SearchCriteria<DataCenterVnetVO> sc = captureSearch();
        String where = sc.getWhereClause();
        assertTrue(where, where.contains("data_center_id"));
        assertFalse(where, where.contains("physical_network_id"));
        assertEquals(2, sc.getValues().size());
    }

    @Test
    public void findVnetAsksForEachVnetOnce() {
        doReturn(Collections.emptyList()).when(dao).listBy(any(SearchCriteria.class));

        dao.findVnet(1L, 205L, "100,100-101");

        assertEquals(4, captureSearch().getValues().size()); // 100, 101, zone, physical network
    }
}
