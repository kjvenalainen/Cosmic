/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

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
package net.server.handlers;

import client.Client;
import net.PacketHandler;
import net.packet.InPacket;
import tools.PacketCreator;

import java.nio.charset.StandardCharsets;

public class CustomPacketHandler implements PacketHandler {
    @Override
    public void handlePacket(InPacket p, Client c) {
        if (p.available() <= 0) {
            return;
        }
        byte[] payload = p.readBytes(p.available());
        if (c.getPlayer() != null && "COSMIC:DAMAGE:POST_REDUCTION:1".equals(new String(payload, StandardCharsets.US_ASCII))) {
            c.enablePostReductionDamageCapability();
            return;
        }
        if (c.getGMLevel() == 4) {//w/e
            c.sendPacket(PacketCreator.customPacket(payload));
        }
    }

    @Override
    public boolean validateState(Client c) {
        return true;
    }
}
