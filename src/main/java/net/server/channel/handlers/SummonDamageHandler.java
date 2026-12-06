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

import client.Character;
import client.Client;
import client.Skill;
import client.SkillFactory;
import client.autoban.AutobanFactory;
import client.inventory.InventoryType;
import client.inventory.Item;
import client.inventory.WeaponType;
import client.status.MonsterStatusEffect;
import constants.skills.Outlaw;
import net.packet.InPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.ItemInformationProvider;
import server.StatEffect;
import server.life.ElementalEffectiveness;
import server.life.Monster;
import server.life.MonsterInformationProvider;
import server.maps.Summon;
import tools.PacketCreator;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public final class SummonDamageHandler extends AbstractDealDamageHandler {
    private static final Logger log = LoggerFactory.getLogger(SummonDamageHandler.class);

    public record SummonAttackTarget(int monsterOid, int damage, short delay) {}

    @Override
    public void handlePacket(InPacket p, Client c) {
        int oid = p.readInt();
        Character player = c.getPlayer();
        if (!player.isAlive()) {
            return;
        }
        Summon summon = null;
        for (Summon sum : player.getSummonsValues()) {
            if (sum.getObjectId() == oid) {
                summon = sum;
            }
        }
        if (summon == null) {
            return;
        }
        Skill summonSkill = SkillFactory.getSkill(summon.getSkill());
        StatEffect summonEffect = summonSkill.getEffect(summon.getSkillLevel());
        p.skip(4);
        List<SummonAttackTarget> targets = new ArrayList<>();
        byte direction = p.readByte();
        int numAttacked = p.readByte();
        p.skip(8); // I failed lol (mob x,y and summon x,y), Thanks Gerald
        for (int x = 0; x < numAttacked; x++) {
            int monsterOid = p.readInt(); // attacked oid
            p.skip(8);
            Point curPos = p.readPos();
            Point nextPos = p.readPos();
            short delay = p.readShort();
            int damage = p.readInt();
            targets.add(new SummonAttackTarget(monsterOid, damage, delay));
        }
        player.getMap().broadcastMessage(player, PacketCreator.summonAttack(player.getId(), summon.getObjectId(),
                direction, targets), summon.getPosition());

        if (player.getMap().isOwnershipRestricted(player)) {
            return;
        }

        boolean magic = summonEffect.getWatk() == 0;
        boolean statBasedSummon = isStatBasedSummon(summon.getSkill());
        int maxDmg = calcMaxDamage(summonEffect, player, magic, statBasedSummon);    // thanks Darter (YungMoozi) for reporting unchecked max dmg
        int minDmg = statBasedSummon ? calcMinStatSummonDamage(summonEffect, player) : 0;
        for (SummonAttackTarget target : targets) {
            int damage = target.damage();
            Monster mob = player.getMap().getMonsterByOid(target.monsterOid());
            if (mob == null || !mob.isAlive()) {
                continue;
            }

            int targetMaxDamage = maxDmg;
            int targetMinDamage = minDmg;
            ElementalEffectiveness effectiveness = mob.getElementalEffectiveness(summonSkill.getElement());
            if (effectiveness == ElementalEffectiveness.IMMUNE) {
                targetMaxDamage = 1;
                targetMinDamage = 1;
            } else if (effectiveness == ElementalEffectiveness.WEAK) {
                targetMaxDamage = (int) Math.ceil(targetMaxDamage * 1.5);
                targetMinDamage = (int) Math.floor(targetMinDamage * 1.5);
            } else if (effectiveness == ElementalEffectiveness.STRONG) {
                targetMaxDamage = (int) Math.ceil(targetMaxDamage * 0.5);
                targetMinDamage = (int) Math.floor(targetMinDamage * 0.5);
            }

            if (damage > 0 && (magic ? mob.isBuffed(client.status.MonsterStatus.MAGIC_IMMUNITY)
                    : mob.isBuffed(client.status.MonsterStatus.WEAPON_IMMUNITY))) {
                damage = 1;
                targetMaxDamage = 1;
                targetMinDamage = 1;
            }

            if (statBasedSummon && damage > 0 && damage < targetMinDamage
                    && !mob.isBuffed(client.status.MonsterStatus.WEAPON_IMMUNITY)
                    && effectiveness != ElementalEffectiveness.IMMUNE) {
                damage = targetMinDamage;
            }

            if (damage > targetMaxDamage) {
                AutobanFactory.DAMAGE_HACK.alert(c.getPlayer(), "Possible packet editing summon damage exploit.");
                final String mobName = MonsterInformationProvider.getInstance().getMobNameFromId(mob.getId());
                log.info("Possible exploit - chr {} used a summon of skillId {} to attack {} with damage {} (max: {})",
                        c.getPlayer().getName(), summon.getSkill(), mobName, damage, targetMaxDamage);
                damage = targetMaxDamage;
            }

            if (damage > 0 && summonEffect.getMonsterStati().size() > 0) {
                if (summonEffect.makeChanceResult()) {
                    mob.applyStatus(player, new MonsterStatusEffect(summonEffect.getMonsterStati(), summonSkill, null, false), summonEffect.isPoison(), 4000);
                }
            }
            player.getMap().damageMonster(player, mob, damage, target.delay());

        }

        if (summon.getSkill() == Outlaw.GAVIOTA) {  // thanks Periwinks for noticing Gaviota not cancelling after grenade toss
            player.cancelEffect(summonEffect, false, -1);
        }
    }

    private static boolean isStatBasedSummon(int skillId) {
        return skillId == 3121006 || skillId == 3221005 || skillId == 5211001 || skillId == 5211002;
    }

    private static int calcMinStatSummonDamage(StatEffect summonEffect, Character player) {
        double attackRate = summonEffect.getWatk();
        double minDamage = (player.getTotalDex() * 2.5 * 0.7 + player.getTotalStr()) * attackRate / 100.0;
        return (int) Math.floor(Math.max(0, minDamage));
    }

    private static int calcMaxDamage(StatEffect summonEffect, Character player, boolean magic, boolean statBasedSummon) {
        if (statBasedSummon) {
            double attackRate = summonEffect.getWatk();
            double maxDamage = (player.getTotalDex() * 2.5 + player.getTotalStr()) * attackRate / 100.0;
            return (int) Math.ceil(Math.max(0, maxDamage));
        }
        double maxDamage;

        if (magic) {
            int matk = Math.max(player.getTotalMagic(), 14);
            maxDamage = player.calculateMaxBaseMagicDamage(matk) * (0.05 * summonEffect.getMatk());
        } else {
            int watk = Math.max(player.getTotalWatk(), 14);
            Item weapon_item = player.getInventory(InventoryType.EQUIPPED).getItem((short) -11);

            int maxBaseDmg;  // thanks Conrad, Atoot for detecting some summons legitimately hitting over the calculated limit
            if (weapon_item != null) {
                maxBaseDmg = player.calculateMaxBaseDamage(watk, ItemInformationProvider.getInstance().getWeaponType(weapon_item.getItemId()));
            } else {
                maxBaseDmg = player.calculateMaxBaseDamage(watk, WeaponType.SWORD1H);
            }

            float summonDmgMod = (maxBaseDmg >= 438) ? 0.054f : 0.077f;
            maxDamage = maxBaseDmg * (summonDmgMod * summonEffect.getWatk());
        }

        return (int) maxDamage;
    }
}
