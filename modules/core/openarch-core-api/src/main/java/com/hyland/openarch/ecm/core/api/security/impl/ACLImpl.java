/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.hyland.openarch.ecm.core.api.security.impl;

import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.EVERYONE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.EVERYTHING;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;

import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.api.security.ACL;
import com.hyland.openarch.ecm.core.api.security.Access;

/**
 * An ACL implementation.
 */
public class ACLImpl extends ArrayList<ACE> implements ACL {

    private static final long serialVersionUID = 1L;

    public ACLImpl() {
        // nothing
    }

    @Override
    public boolean add(ACE ace) {
        // don't insert duplicates
        if (this.contains(ace)) {
            return false;
        }
        int index = this.indexOf(ACE.BLOCK);
        if (index >= 0) {
            // add before block
            super.add(index, ace);
        } else {
            // add at end
            super.add(ace);
        }
        return true;
    }

    @Override
    public boolean replace(ACE oldACE, ACE newACE) {
        int index = this.indexOf(oldACE);
        if (index == -1) {
            return false;
        }
        super.remove(oldACE);
        super.add(index, newACE);
        return true;
    }

    @Override
    public boolean removeByPrincipal(String principal) {
        boolean aclChanged = false;
        for (Iterator<ACE> it = this.iterator(); it.hasNext();) {
            ACE ace = it.next();
            if (ace.getPrincipal().equals(principal)) {
                it.remove();
                aclChanged = true;
            }
        }
        return aclChanged;
    }

    @Override
    public ACL clone() {
        ACLImpl copy = new ACLImpl();
        for (ACE ace : this) {
            copy.add(ace.clone());
        }
        return copy;
    }

    @Override
    public Access getAccess(Collection<String> principals, Collection<String> permissions) {
        for (ACE ace : this) {
            if (ace.isEffective()) {
                String acePerm = ace.getPermission();
                String aceUser = ace.getPrincipal();
                for (String principal : principals) {
                    if (principalsMatch(aceUser, principal)) {
                        for (String permission : permissions) {
                            if (permissionsMatch(acePerm, permission)) {
                                return ace.isGranted() ? Access.GRANT : Access.DENY;
                            }
                        }
                    }
                }
            }
        }
        return Access.UNKNOWN;
    }

    private static boolean permissionsMatch(String acePerm, String permission) {
        return EVERYTHING.equals(acePerm) || acePerm.equals(permission);
    }

    private static boolean principalsMatch(String acePrincipal, String principal) {
        return EVERYONE.equals(acePrincipal) || acePrincipal.equals(principal);
    }

}
