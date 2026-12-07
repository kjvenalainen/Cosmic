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
import client.Skill;
import client.SkillFactory;
import client.inventory.Equip;
import client.inventory.Inventory;
import client.inventory.InventoryType;
import client.inventory.Item;
import client.inventory.manipulator.InventoryManipulator;
import client.status.MonsterStatus;
import client.status.MonsterStatusEffect;
import config.YamlConfig;
import constants.id.MapId;
import constants.inventory.ItemConstants;
import constants.skills.Aran;
import constants.skills.Hero;
import constants.skills.Page;
import constants.skills.Paladin;
import net.AbstractPacketHandler;
import net.packet.InPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.StatEffect;
import server.life.LifeFactory;
import server.life.LifeFactory.loseItem;
import server.life.MobAttackInfo;
import server.life.MobAttackInfoFactory;
import server.life.MobSkill;
import server.life.MobSkillFactory;
import server.life.MobSkillType;
import server.life.Monster;
import server.maps.MapObject;
import server.maps.MapleMap;
import tools.PacketCreator;
import tools.Randomizer;

import java.awt.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public final class TakeDamageHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(TakeDamageHandler.class);

    @Override
    public void handlePacket(InPacket p, Client c) {
        List<Character> banishPlayers = new ArrayList<>();

        Character chr = c.getPlayer();
        int clientTimestamp = p.readInt();
        byte damagefrom = p.readByte();
        int element = p.readByte() & 0xFF;
        int damage = p.readInt();
        int oid = 0, monsteridfrom = 0, pgmr = 0, direction = 0;
        int pos_x = 0, pos_y = 0, fake = 0;
        boolean is_pgmr = false, is_pg = true, is_deadly = false;
        int mpattack = 0;
        Monster attacker = null;
        MobAttackInfo attackInfo = null;
        boolean guardianMarker = false;
        int guardianSkillId = 0;
        boolean neutralisedAttacker = false;
        final MapleMap map = chr.getMap();
        if (damagefrom != -3 && damagefrom != -4) {
            monsteridfrom = p.readInt();
            oid = p.readInt();

            try {
                MapObject mmo = map.getMapObject(oid);
                if (mmo instanceof Monster) {
                    attacker = (Monster) mmo;
                    if (attacker.getId() != monsteridfrom) {
                        attacker = null;
                    }
                }

                if (attacker != null) {
                    neutralisedAttacker = attacker.isBuffed(MonsterStatus.NEUTRALISE);

                } else if (damagefrom != 0 || !map.removeSelfDestructive(oid)) {    // thanks inhyuk for noticing self-destruct damage not being handled properly
                    return;
                }
            } catch (ClassCastException e) {
                //this happens due to mob on last map damaging player just before changing maps
                log.warn("Attack is not a mob-type, rather is a {} entity", map.getMapObject(oid).getClass().getSimpleName(), e);
                return;
            }

            direction = p.readByte();
            if (p.available() != 0) {
                if (p.available() != 8 || damagefrom != -1 || damage != 0 || element != 0) {
                    reconcileGuardianPrediction(chr, attacker, oid);
                    return;
                }
                byte[] marker = p.readBytes(4);
                guardianSkillId = p.readInt();
                if (marker.length != 4 || marker[0] != 'G' || marker[1] != 'R' || marker[2] != 'D' || marker[3] != 1
                        || (guardianSkillId != Hero.GUARDIAN && guardianSkillId != Paladin.GUARDIAN)) {
                    reconcileGuardianPrediction(chr, attacker);
                    return;
                }
                guardianMarker = true;
                if (!isValidGuardianContact(chr, c, attacker, monsteridfrom, guardianSkillId, clientTimestamp)) {
                    reconcileGuardianPrediction(chr, attacker, oid);
                    return;
                }
                c.enablePostReductionDamageCapability();
                applyGuardianStun(chr, attacker, guardianSkillId);
            }
        }
        if (neutralisedAttacker && !guardianMarker) {
            return;
        }
        if (attacker != null && damagefrom >= 0) {
            attackInfo = MobAttackInfoFactory.getMobAttackInfo(attacker, damagefrom);
        }
        boolean hasServerAttackData = attackInfo != null || damagefrom == -1;
        boolean postReductionContract = c.supportsPostReductionDamage() && attacker != null
                && damagefrom != -2 && hasServerAttackData;
        if (damagefrom != -1 && damagefrom != -2 && attackInfo != null) {
            if (attackInfo.isDeadlyAttack()) {
                mpattack = chr.getMp() - 1;
                is_deadly = true;
            }
            mpattack += attackInfo.getMpBurn();
        }
        if (!postReductionContract && attacker != null && damagefrom != -2
                && (damage > 0 || (damage == 0 && damagefrom == -1)) && hasServerAttackData) {
            boolean magicHit = attackInfo != null && attackInfo.isMagic();
            int reconstructed = reconstructMonsterHit(chr, attacker, attackInfo, magicHit, c.supportsPostReductionDamage());
            int expected = isDeadlyAttack(attackInfo) ? Math.max(0, chr.getHp() - 1)
                    : applyIncomingReductions(chr, attacker, damagefrom, mpattack, reconstructed, magicHit);
            // The unversioned v83 field can safely opt in when it exactly matches
            // a distinct server-computed post-reduction value. Pre-reduction
            // clients continue through the legacy path.
            if (expected != reconstructed && damage == expected) {
                c.enablePostReductionDamageCapability();
                postReductionContract = true;
            } else if (damage > 0 && damage != reconstructed) {
                client.autoban.AutobanFactory.DAMAGE_HACK.addPoint(chr.getAutobanManager(),
                        "TAKE_DAMAGE does not match either contract: reported=" + damage
                                + " raw=" + reconstructed + " postReduction=" + expected
                                + " mob=" + attacker.getId() + " attack=" + damagefrom);
                return;
            }
        }
        if (postReductionContract && damage < -1) {
            client.autoban.AutobanFactory.DAMAGE_HACK.addPoint(chr.getAutobanManager(),
                    "Invalid negative TAKE_DAMAGE value: " + damage);
            return;
        }
        boolean validatedSuccessfulHit = damage > 0;
        int powerGuardReflection = 0;
        if (postReductionContract && !guardianMarker && damage >= 0) {
            boolean magicHit = attackInfo != null && attackInfo.isMagic();
            int reconstructed = reconstructMonsterHit(chr, attacker, attackInfo, magicHit, c.supportsPostReductionDamage());
            int expected = isDeadlyAttack(attackInfo) ? Math.max(0, chr.getHp() - 1)
                    : applyIncomingReductions(chr, attacker, damagefrom, mpattack, reconstructed, magicHit);
            if (damage > 0 && damage != expected) {
                client.autoban.AutobanFactory.DAMAGE_HACK.addPoint(chr.getAutobanManager(),
                        "TAKE_DAMAGE mismatch: reported=" + damage + " expected=" + expected
                                + " mob=" + attacker.getId() + " attack=" + damagefrom);
                return;
            }
            validatedSuccessfulHit = reconstructed > 0 && damage == expected
                    && chr.getBuffedValue(BuffStat.DIVINE_BODY) == null;
            if (damage > 0) {
                damage = expected;
            }
            powerGuardReflection = isDeadlyAttack(attackInfo) ? 0
                    : calculatePowerGuardReflection(chr, attacker, damagefrom,
                    magicHit ? reconstructed : applyInvincible(chr, reconstructed));
        }
        if (attacker != null && (postReductionContract ? validatedSuccessfulHit : damage > 0)) {
            applyMonsterItemLoss(chr, c, attacker, map);
        }
        if (damagefrom != -1 && damagefrom != -2 && attacker != null) {
            if (attackInfo != null) {
                MobAttackInfo currentAttackInfo = attackInfo;
                Optional<MobSkillType> possibleType = MobSkillType.from(currentAttackInfo.getDiseaseSkill());
                Optional<MobSkill> possibleMobSkill = possibleType.map(type -> MobSkillFactory.getMobSkillOrThrow(type, currentAttackInfo.getDiseaseLevel()));
                if (possibleMobSkill.isPresent() && (postReductionContract ? validatedSuccessfulHit : damage > 0)) {
                    possibleMobSkill.get().applyEffect(chr, attacker, false, banishPlayers);
                }

                attacker.setMp(attacker.getMp() - attackInfo.getMpCon());
                if (chr.getBuffedValue(BuffStat.MANA_REFLECTION) != null
                        && (postReductionContract ? validatedSuccessfulHit : damage > 0) && !attacker.isBoss()) {
                    int jobid = chr.getJob().getId();
                    if (jobid == 212 || jobid == 222 || jobid == 232) {
                        int id = jobid * 10000 + 1002;
                        Skill manaReflectSkill = SkillFactory.getSkill(id);
                        if (chr.isBuffFrom(BuffStat.MANA_REFLECTION, manaReflectSkill) && chr.getSkillLevel(manaReflectSkill) > 0 && manaReflectSkill.getEffect(chr.getSkillLevel(manaReflectSkill)).makeChanceResult()) {
                            int bouncedamage = ((postReductionContract ? reconstructMonsterHit(chr, attacker, attackInfo, attackInfo.isMagic(), c.supportsPostReductionDamage()) : damage)
                                    * manaReflectSkill.getEffect(chr.getSkillLevel(manaReflectSkill)).getX() / 100);
                            if (bouncedamage > attacker.getMaxHp() / 5) {
                                bouncedamage = attacker.getMaxHp() / 5;
                            }
                            map.damageMonster(chr, attacker, bouncedamage);
                            map.broadcastMessage(chr, PacketCreator.damageMonster(oid, bouncedamage), true);
                            chr.sendPacket(PacketCreator.showOwnBuffEffect(id, 5));
                            map.broadcastMessage(chr, PacketCreator.showBuffEffect(chr.getId(), id, 5), false);
                        }
                    }
                }
            }
        }

        if (damage == -1) {
            fake = 4020002 + (chr.getJob().getId() / 10 - 40) * 100000;
        }

        if (guardianMarker) {
            // A validated zero-damage block is neither a hit nor a miss for the miss tracker.
        } else if (postReductionContract ? validatedSuccessfulHit : damage > 0) {
            chr.getAutobanManager().resetMisses();
        } else {
            chr.getAutobanManager().addMiss();
        }

        //in dojo player cannot use pot, so deadly attacks should be turned off as well
        if (is_deadly && MapId.isDojo(chr.getMap().getId()) && !YamlConfig.config.server.USE_DEADLY_DOJO) {
            damage = 0;
            mpattack = 0;
        }

        if ((damage > 0 || (postReductionContract && validatedSuccessfulHit)) && !chr.isHidden() && !guardianMarker) {
            if (attacker != null) {
                if (damagefrom == -1) {
                    if (chr.getBuffedValue(BuffStat.POWERGUARD) != null) { // PG works on bosses, but only at half of the rate.
                        int bouncedamage = postReductionContract ? powerGuardReflection
                                : calculatePowerGuardReflection(chr, attacker, damagefrom, damage);
                        if (!postReductionContract) {
                            damage -= bouncedamage;
                        }
                        map.damageMonster(chr, attacker, bouncedamage);
                        map.broadcastMessage(chr, PacketCreator.damageMonster(oid, bouncedamage), false, true);
                        attacker.aggroMonsterDamage(chr, bouncedamage);
                    }
                    StatEffect bPressure = chr.getBuffEffect(BuffStat.BODY_PRESSURE); // thanks Atoot for noticing an issue on Body Pressure neutralise
                    if (bPressure != null) {
                        Skill skill = SkillFactory.getSkill(Aran.BODY_PRESSURE);
                        if (!attacker.alreadyBuffedStats().contains(MonsterStatus.NEUTRALISE)) {
                            if (!attacker.isBoss() && bPressure.makeChanceResult()) {
                                attacker.applyStatus(chr, new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.NEUTRALISE, 1), skill, null, false), false, (bPressure.getDuration() / 10) * 2, false);
                            }
                        }
                    }
                }

                if (!postReductionContract) {
                    StatEffect cBarrier = chr.getBuffEffect(BuffStat.COMBO_BARRIER);  // thanks BHB for noticing Combo Barrier buff not working
                    if (cBarrier != null) {
                        damage *= (cBarrier.getX() / 1000.0);
                    }
                }
            }
            if (!postReductionContract && damagefrom != -3 && damagefrom != -4) {
                int achilles = 0;
                Skill achilles1 = null;
                int jobid = chr.getJob().getId();
                if (jobid < 200 && jobid % 10 == 2) {
                    achilles1 = SkillFactory.getSkill(jobid * 10000 + (jobid == 112 ? 4 : 5));
                    achilles = chr.getSkillLevel(achilles1);
                }
                if (achilles != 0 && achilles1 != null) {
                    damage *= (achilles1.getEffect(achilles).getX() / 1000.0);
                }

                Skill highDef = SkillFactory.getSkill(Aran.HIGH_DEFENSE);
                int hdLevel = chr.getSkillLevel(highDef);
                if (highDef != null && hdLevel > 0) {
                    damage *= Math.ceil(highDef.getEffect(hdLevel).getX() / 1000.0);
                }
            }
            if (postReductionContract && chr.isRidingBattleship()) {
                chr.decreaseBattleshipHp(damage);
            }
            Integer mesoguard = chr.getBuffedValue(BuffStat.MESOGUARD);
            if (chr.getBuffedValue(BuffStat.MAGIC_GUARD) != null && mpattack == 0) {
                int mploss = (int) (damage * (chr.getBuffedValue(BuffStat.MAGIC_GUARD).doubleValue() / 100.0));
                int hploss = damage - mploss;

                int curmp = chr.getMp();
                if (mploss > curmp) {
                    hploss += mploss - curmp;
                    mploss = curmp;
                }

                chr.addMPHP(-hploss, -mploss);
            } else if (mesoguard != null) {
                if (!postReductionContract) {
                    damage = Math.round(damage / 2);
                }
                int mesoloss = (int) Math.floor(damage * (mesoguard.doubleValue() / 100.0));
                if (chr.getMeso() < mesoloss) {
                    chr.gainMeso(-chr.getMeso(), false);
                    chr.cancelBuffStats(BuffStat.MESOGUARD);
                } else {
                    chr.gainMeso(-mesoloss, false);
                }
                chr.addMPHP(-damage, -mpattack);
            } else {
                if (!postReductionContract && chr.isRidingBattleship()) {
                    chr.decreaseBattleshipHp(damage);
                }
                chr.addMPHP(-damage, -mpattack);
            }
        }
        if (!chr.isHidden()) {
            map.broadcastMessage(chr, PacketCreator.damagePlayer(damagefrom, monsteridfrom, chr.getId(), damage, fake, direction, is_pgmr, pgmr, is_pg, oid, pos_x, pos_y), false);
        } else {
            map.broadcastGMMessage(chr, PacketCreator.damagePlayer(damagefrom, monsteridfrom, chr.getId(), damage, fake, direction, is_pgmr, pgmr, is_pg, oid, pos_x, pos_y), false);
        }
        if (MapId.isDojo(map.getId())) {
            chr.setDojoEnergy(chr.getDojoEnergy() + YamlConfig.config.server.DOJO_ENERGY_DMG);
            c.sendPacket(PacketCreator.getEnergy("energy", chr.getDojoEnergy()));
        }

        for (Character player : banishPlayers) {  // chill, if this list ever gets non-empty an attacker does exist, trust me :)
            player.changeMapBanish(attacker.getBanish());
        }
    }

    private static int reconstructMonsterHit(Character chr, Monster attacker, MobAttackInfo attackInfo, boolean magic, boolean postReductionClient) {
        if (chr == null || !chr.isAlive() || attacker == null || !attacker.isAlive() || attacker.isBuffed(MonsterStatus.NEUTRALISE)
                || attacker.isBuffed(MonsterStatus.INERTMOB) || chr.getBuffedValue(BuffStat.DIVINE_BODY) != null) {
            return 0;
        }

        int power = attackInfo != null && attackInfo.getDamage() != null ? attackInfo.getDamage()
                : (magic ? attacker.getStats().getMADamage() : attacker.getPADamage());
        // OpenStoryRS renders Doom as a blue snail and reports its NX attack power.
        // Keep legacy clients on their existing damage contract.
        if (postReductionClient && attacker.isBuffed(MonsterStatus.DOOM)) {
            Monster snail = LifeFactory.getMonster(100101);
            if (snail != null) {
                power = magic ? snail.getStats().getMADamage() : snail.getPADamage();
            }
        }
        MonsterStatus flatStatus = magic ? MonsterStatus.MATK : MonsterStatus.WATK;
        MonsterStatusEffect flatEffect = attacker.getStati(flatStatus);
        if (flatEffect != null) {
            int flat = flatEffect.getStati().getOrDefault(flatStatus, 0);
            boolean threaten = !magic && flatEffect.getSkill() != null && flatEffect.getSkill().getId() == Page.THREATEN;
            if (threaten) {
                power = (int) ((long) Math.max(0, power) * Math.max(0, Math.min(100, 100 + flat)) / 100);
            } else {
                power = Math.max(0, power + flat);
            }
        }

        MonsterStatus attackUp = magic ? MonsterStatus.MAGIC_ATTACK_UP : MonsterStatus.WEAPON_ATTACK_UP;
        MonsterStatusEffect attackUpEffect = attacker.getStati(attackUp);
        if (attackUpEffect != null) {
            int percent = Math.max(0, Math.min(500, attackUpEffect.getStati().getOrDefault(attackUp, 100)));
            power = (int) ((long) power * percent / 100);
        }
        power = Math.max(1, Math.min(29999, power));

        int defense = 0;
        for (Item item : chr.getInventory(InventoryType.EQUIPPED).list()) {
            if (item instanceof Equip equip) {
                defense += magic ? equip.getMdef() : equip.getWdef();
            }
        }
        Integer defenseBuff = chr.getBuffedValue(magic ? BuffStat.MDEF : BuffStat.WDEF);
        if (defenseBuff != null) {
            defense += defenseBuff;
        }
        defense = Math.max(0, Math.min(999, defense));
        double minimum = power * 0.85;
        double base = power + (minimum - power) * minimum / 9_999_999.0;
        int defenseReduction = defense * 3 / 4;
        return Math.max(1, (int) Math.floor(base - defenseReduction));
    }

    private static int applyInvincible(Character chr, int damage) {
        Integer percent = chr.getBuffedValue(BuffStat.INVINCIBLE);
        if (percent == null) {
            return damage;
        }
        return damage * (100 - Math.max(0, Math.min(100, percent))) / 100;
    }

    private static int calculatePowerGuardReflection(Character chr, Monster attacker, int damagefrom, int damage) {
        Integer percent = chr.getBuffedValue(BuffStat.POWERGUARD);
        if (percent == null || attacker == null || damagefrom != -1 || damage <= 0) {
            return 0;
        }
        int divisor = attacker.isBoss() ? 200 : 100;
        return Math.min(damage * Math.max(0, percent) / divisor, attacker.getMaxHp() / 10);
    }

    private static int applyIncomingReductions(Character chr, Monster attacker, int damagefrom, int mpattack, int damage, boolean magic) {
        if (damage <= 0 || chr.getBuffedValue(BuffStat.DIVINE_BODY) != null) {
            return 0;
        }
        int result = magic ? damage : applyInvincible(chr, damage);
        result -= calculatePowerGuardReflection(chr, attacker, damagefrom, result);

        StatEffect comboBarrier = chr.getBuffEffect(BuffStat.COMBO_BARRIER);
        if (comboBarrier != null) {
            result = result * Math.max(0, Math.min(1000, comboBarrier.getX())) / 1000;
        }

        int jobId = chr.getJob().getId();
        int achillesSkillId = jobId < 200 && jobId % 10 == 2 ? jobId * 10000 + (jobId == 112 ? 4 : 5) : 0;
        if (achillesSkillId != 0) {
            Skill achilles = SkillFactory.getSkill(achillesSkillId);
            int level = chr.getSkillLevel(achilles);
            if (level > 0) {
                result = result * Math.max(0, Math.min(1000, achilles.getEffect(level).getX())) / 1000;
            }
        }

        Skill highDefense = SkillFactory.getSkill(Aran.HIGH_DEFENSE);
        int highDefenseLevel = chr.getSkillLevel(highDefense);
        if (highDefenseLevel > 0) {
            result = result * Math.max(0, Math.min(1000, highDefense.getEffect(highDefenseLevel).getX())) / 1000;
        }

        Integer mesoGuard = chr.getBuffedValue(BuffStat.MESOGUARD);
        boolean magicGuard = chr.getBuffedValue(BuffStat.MAGIC_GUARD) != null;
        if (mesoGuard != null && (!magicGuard || mpattack > 0)) {
            result = (result + 1) / 2;
        }
        return Math.max(0, result);
    }

    private static boolean isDeadlyAttack(MobAttackInfo attackInfo) {
        return attackInfo != null && attackInfo.isDeadlyAttack();
    }

    private static boolean isValidGuardianContact(Character chr, Client client, Monster attacker, int monsterId, int skillId, int clientTimestamp) {
        if (attacker == null || !attacker.isAlive() || attacker.isBoss() || attacker.getId() != monsterId || attacker.isBuffed(MonsterStatus.INERTMOB)
                || attacker.isBuffed(MonsterStatus.NEUTRALISE)
                || !chr.isAlive() || (chr.getJob().getId() != 112 && chr.getJob().getId() != 122)) {
            return false;
        }
        int expectedSkill = chr.getJob().getId() == 112 ? Hero.GUARDIAN : Paladin.GUARDIAN;
        if (skillId != expectedSkill) {
            return false;
        }
        Skill skill = SkillFactory.getSkill(skillId);
        int level = chr.getSkillLevel(skill);
        if (level <= 0 || skill.getEffect(level) == null) {
            return false;
        }
        Item shield = chr.getInventory(InventoryType.EQUIPPED).getItem((short) -10);
        if (!(shield instanceof Equip) || shield.getItemId() / 10000 != 109) {
            return false;
        }
        if (chr.getMap() != attacker.getMap() || chr.getPosition().distanceSq(attacker.getPosition()) > 110.0 * 110.0) {
            return false;
        }
        return client.acceptGuardianContact(chr.getMap().getId(), attacker.getObjectId(), clientTimestamp, System.nanoTime());
    }

    private static void applyGuardianStun(Character chr, Monster attacker, int skillId) {
        MonsterStatusEffect active = attacker.getStati(MonsterStatus.STUN);
        if (active != null) {
            chr.sendPacket(PacketCreator.applyMonsterStatus(attacker.getObjectId(), active, null));
            return;
        }
        Skill skill = SkillFactory.getSkill(skillId);
        int level = chr.getSkillLevel(skill);
        StatEffect effect = skill.getEffect(level);
        MonsterStatusEffect stun = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.STUN, 1), skill, null, false);
        if (attacker.isBoss() || effect.getDuration() <= 0 || !attacker.applyStatus(chr, stun, false, effect.getDuration())) {
            reconcileGuardianPrediction(chr, attacker, attacker.getObjectId());
        }
    }

    private static void reconcileGuardianPrediction(Character chr, Monster attacker) {
        if (attacker != null) {
            reconcileGuardianPrediction(chr, attacker, attacker.getObjectId());
        }
    }

    private static void reconcileGuardianPrediction(Character chr, Monster attacker, int monsterObjectId) {
        if (attacker != null) {
            MonsterStatusEffect active = attacker.getStati(MonsterStatus.STUN);
            if (active != null) {
                chr.sendPacket(PacketCreator.applyMonsterStatus(monsterObjectId, active, null));
                return;
            }
        }
        chr.sendPacket(PacketCreator.cancelMonsterStatus(monsterObjectId, Collections.singletonMap(MonsterStatus.STUN, 1)));
    }

    private static void applyMonsterItemLoss(Character chr, Client client, Monster attacker, MapleMap map) {
        List<loseItem> loseItems = attacker.getStats().loseItem();
        if (loseItems == null) {
            return;
        }
        if (chr.getBuffEffect(BuffStat.AURA) == null) {
            final int playerPos = chr.getPosition().x;
            byte dropDirection = 1;
            Point pos = new Point(0, chr.getPosition().y);
            for (loseItem lostItem : loseItems) {
                InventoryType type = ItemConstants.getInventoryType(lostItem.getId());
                int dropCount = 0;
                for (byte i = 0; i < lostItem.getX(); i++) {
                    if (Randomizer.nextInt(100) < lostItem.getChance()) {
                        dropCount++;
                    }
                }
                if (dropCount <= 0) {
                    continue;
                }
                Inventory inventory = chr.getInventory(type);
                inventory.lockInventory();
                int quantity;
                try {
                    quantity = Math.min(chr.countItem(lostItem.getId()), dropCount);
                    InventoryManipulator.removeById(client, type, lostItem.getId(), quantity, false, false);
                } finally {
                    inventory.unlockInventory();
                }
                if (lostItem.getId() == 4031868) {
                    chr.updateAriantScore();
                }
                for (byte i = 0; i < quantity; i++) {
                    pos.x = playerPos + ((dropDirection % 2 == 0) ? 25 * (dropDirection + 1) / 2 : -25 * (dropDirection / 2));
                    map.spawnItemDrop(chr, chr, new Item(lostItem.getId(), (short) 0, (short) 1), map.calcDropPos(pos, chr.getPosition()), true, true);
                    dropDirection++;
                }
            }
        }
        map.removeMapObject(attacker);
    }
}
