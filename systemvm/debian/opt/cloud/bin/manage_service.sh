#!/usr/bin/env bash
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

# keepalived is stopped on the backup router while the networks of the primary one change.
# It stays stopped until it is started here or the networks of this router have changed as
# well (see CsRedundant.py), whatever else is configured on the router meanwhile.
PAUSED=/run/keepalived.paused

if [ "$2" = "keepalived" ]
then
    if [ "$1" = "stop" ]
    then
        # The caller may not know yet that this router has just taken over
        if "$(dirname "$0")/checkrouter.sh" | grep -q PRIMARY
        then
            echo "This router is primary, keepalived is not stopped"
            exit 1
        fi
        touch $PAUSED
    else
        rm -f $PAUSED
    fi
fi

systemctl $1 $2
