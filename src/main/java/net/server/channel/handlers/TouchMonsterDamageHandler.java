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
package net.server.channel.handlers;

import client.BuffStat;
import client.Character;
import client.Client;
import client.Job;
import client.Skill;
import client.SkillFactory;
import client.status.MonsterStatus;
import constants.skills.Aran;
import constants.skills.Marauder;
import constants.skills.ThunderBreaker;
import net.packet.InPacket;
import server.life.Monster;

import java.awt.Point;
import java.util.Map;

public final class TouchMonsterDamageHandler extends AbstractDealDamageHandler {
    @Override
    public final void handlePacket(InPacket p, Client c) {
        Character chr = c.getPlayer();
        if (!chr.isAlive() || chr.getMap() == null) {
            return;
        }

        AttackInfo attack = parseDamage(p, chr, false, false);
        if (attack.ranged || attack.magic || attack.numAttacked != 1 || attack.numDamage != 1 || attack.targets.size() != 1) {
            return;
        }

        int skillId = attack.skill;
        boolean validEnergyCharge = (skillId == Marauder.ENERGY_CHARGE && chr.getJob().isA(Job.MARAUDER))
                || (skillId == ThunderBreaker.ENERGY_CHARGE && chr.getJob().isA(Job.THUNDERBREAKER1));
        boolean validBodyPressure = skillId == Aran.BODY_PRESSURE && chr.getJob().isA(Job.ARAN1)
                && chr.getBuffEffect(BuffStat.BODY_PRESSURE) != null;
        if (!validEnergyCharge && !validBodyPressure) {
            return;
        }
        Skill skill = SkillFactory.getSkill(skillId);
        if (chr.getSkillLevel(skill) <= 0 || validEnergyCharge && chr.getEnergyBar() != 15000) {
            return;
        }

        Map.Entry<Integer, AttackTarget> target = attack.targets.entrySet().iterator().next();
        if (target.getValue().damageLines().size() != 1) {
            return;
        }
        Monster mob = chr.getMap().getMonsterByOid(target.getKey());
        if (mob == null || !mob.isAlive() || mob.isBuffed(MonsterStatus.INERTMOB)) {
            return;
        }
        Point playerPosition = chr.getPosition();
        Point mobPosition = mob.getPosition();
        if (Math.abs(playerPosition.x - mobPosition.x) > 60 || Math.abs(playerPosition.y - mobPosition.y) > 80
                || !c.acceptTouchMonsterContact(chr.getMap().getId(), mob.getObjectId(), System.nanoTime())) {
            return;
        }

        applyAttack(attack, chr, 1);
    }
}
