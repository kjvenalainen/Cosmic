/*
    This file is part of the HeavenMS MapleStory Server
    Copyleft (L) 2016 - 2019 RonanLana

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
/* Holy Stone
	Holy Ground at the Snowfield (211040401)
	3rd job advancement - Automatic Advancement.
 */

var status;

function start() {
    status = -1;
    action(1, 0);
}

function action(mode, type) {
    if (mode == -1) {
        cm.dispose();
        return;
    }

    if (mode == 0 && type > 0) {
        cm.dispose();
        return;
    }

    if (mode == 1) {
        status++;
    } else {
        status--;
    }

    if (status == 0) {
        if (cm.getPlayer().gotPartyQuestItem("JBQ") && !cm.haveItem(4031058, 1)) {
            if (!cm.canHold(4031058)) {
                cm.sendNext("You must have a free ETC slot available before continuing.");
                cm.dispose();
            } else {
                cm.sendNext("You have done well to find me. I shall grant you the necklace you seek.");
            }
        } else {
            cm.dispose();
        }
    } else if (status == 1) {
        cm.sendOk("Take this necklace and go back.");
        cm.gainItem(4031058, 1);
        cm.dispose();
    } else {
        cm.sendOk("Unexpected branch.");
        cm.dispose();
    }
}
