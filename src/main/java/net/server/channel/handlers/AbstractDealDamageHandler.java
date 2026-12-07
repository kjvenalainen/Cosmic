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
import client.Job;
import client.Skill;
import client.SkillFactory;
import client.inventory.InventoryType;
import client.inventory.Item;
import client.inventory.WeaponType;
import client.autoban.AutobanFactory;
import client.status.MonsterStatus;
import client.status.MonsterStatusEffect;
import config.YamlConfig;
import constants.game.GameConstants;
import constants.id.ItemId;
import constants.id.MapId;
import constants.id.MobId;
import constants.skills.Aran;
import constants.skills.Archer;
import constants.skills.Assassin;
import constants.skills.Bandit;
import constants.skills.Beginner;
import constants.skills.Bishop;
import constants.skills.BlazeWizard;
import constants.skills.Bowmaster;
import constants.skills.Brawler;
import constants.skills.Buccaneer;
import constants.skills.ChiefBandit;
import constants.skills.Cleric;
import constants.skills.Corsair;
import constants.skills.Crossbowman;
import constants.skills.Crusader;
import constants.skills.DarkKnight;
import constants.skills.DawnWarrior;
import constants.skills.DragonKnight;
import constants.skills.Evan;
import constants.skills.FPArchMage;
import constants.skills.FPMage;
import constants.skills.FPWizard;
import constants.skills.Fighter;
import constants.skills.Gunslinger;
import constants.skills.Hermit;
import constants.skills.Hero;
import constants.skills.Hunter;
import constants.skills.ILArchMage;
import constants.skills.ILMage;
import constants.skills.Legend;
import constants.skills.Marauder;
import constants.skills.Marksman;
import constants.skills.NightLord;
import constants.skills.NightWalker;
import constants.skills.Noblesse;
import constants.skills.Outlaw;
import constants.skills.Page;
import constants.skills.Paladin;
import constants.skills.Ranger;
import constants.skills.Rogue;
import constants.skills.Shadower;
import constants.skills.Sniper;
import constants.skills.Spearman;
import constants.skills.SuperGM;
import constants.skills.ThunderBreaker;
import constants.skills.WhiteKnight;
import constants.skills.WindArcher;
import net.AbstractPacketHandler;
import net.packet.InPacket;
import net.server.PlayerBuffValueHolder;
import scripting.AbstractPlayerInteraction;
import server.StatEffect;
import server.ItemInformationProvider;
import server.TimerManager;
import server.life.Element;
import server.life.ElementalEffectiveness;
import server.life.MobSkill;
import server.life.MobSkillFactory;
import server.life.MobSkillId;
import server.life.MobSkillType;
import server.life.Monster;
import server.life.MonsterDropEntry;
import server.life.MonsterInformationProvider;
import server.maps.MapItem;
import server.maps.MapObject;
import server.maps.MapleMap;
import tools.PacketCreator;
import tools.Randomizer;
import server.WeaponCharge;

import java.awt.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import static java.util.concurrent.TimeUnit.MINUTES;
import static java.util.concurrent.TimeUnit.SECONDS;

public abstract class AbstractDealDamageHandler extends AbstractPacketHandler {
    private static final int EXPLODED_MESO_SPREAD_DELAY = 100;
    private static final int EXPLODED_MESO_MAX_DELAY = 1000;
    static final int HIGH_DAMAGE_CAP = 999_999;

    public static class AttackInfo {

        public int numAttacked, numDamage, numAttackedAndDamage, skill, skilllevel, stance, direction, rangedirection, charge, display;
        public Map<Integer, AttackTarget> targets;
        public boolean ranged, magic;
        public int speed = 4;
        public Point position = new Point();
        public List<Integer> explodedMesos;
        public Short attackDelay;
        public StatEffect weaponChargeEffect;
        public Skill weaponChargeSkill;
        public int weaponChargeLevel;
        public Long weaponChargeStart;

        public StatEffect getAttackEffect(Character chr, Skill theSkill) {
            Skill mySkill = theSkill;
            if (mySkill == null) {
                mySkill = SkillFactory.getSkill(skill);
            }

            int skillLevel = chr.getSkillLevel(mySkill);
            if (skillLevel == 0 && GameConstants.isPqSkillMap(chr.getMapId()) && GameConstants.isPqSkill(mySkill.getId())) {
                skillLevel = 1;
            }

            if (skillLevel == 0) {
                return null;
            }
            if (display > 80) { //Hmm
                if (!mySkill.getAction()) {
                    AutobanFactory.FAST_ATTACK.autoban(chr, "WZ Edit; adding action to a skill: " + display);
                    return null;
                }
            }
            return mySkill.getEffect(skillLevel);
        }
    }

    // TODO: add position
    public record AttackTarget(short delay, List<Integer> damageLines) {}

    protected void applyAttack(AttackInfo attack, final Character player, int attackCount) {
        final MapleMap map = player.getMap();
        if (map.isOwnershipRestricted(player)) {
            return;
        }

        Skill theSkill = null;
        StatEffect attackEffect = null;
        final int job = player.getJob().getId();
        try {
            if (player.isBanned()) {
                return;
            }
            if (attack.skill != 0) {
                theSkill = SkillFactory.getSkill(attack.skill); // thanks Conrad for noticing some Aran skills not consuming MP
                attackEffect = attack.getAttackEffect(player, theSkill); //returns back the player's attack effect so we are gucci
                if (attackEffect == null) {
                    player.sendPacket(PacketCreator.enableActions());
                    return;
                }

                if (attack.skill == Ranger.MORTAL_BLOW || attack.skill == Sniper.MORTAL_BLOW) {
                    if (player.isAlive() && attack.ranged && !attack.magic && attack.numAttacked == 1
                            && attack.numDamage == 1 && attack.targets.size() == 1
                            && ((attack.skill == Ranger.MORTAL_BLOW && (job == 311 || job == 312))
                            || (attack.skill == Sniper.MORTAL_BLOW && (job == 321 || job == 322)))) {
                        Map.Entry<Integer, AttackTarget> target = attack.targets.entrySet().iterator().next();
                        Monster monster = map.getMonsterByOid(target.getKey());
                        List<Integer> damageLines = target.getValue().damageLines();
                        if (damageLines.size() == 1 && monster != null && mortalBlowEligible(monster.isBoss(), monster.getHp(),
                                monster.getMaxHp(), attackEffect.getX())) {
                            int damage = damageLines.get(0);
                            if (damage < 0) {
                                damage &= Integer.MAX_VALUE;
                            }
                            map.damageMonster(player, monster, damage, target.getValue().delay());
                        }
                    }
                    return;
                }

                if (attack.skill != Aran.BODY_PRESSURE && attack.skill != Marauder.ENERGY_CHARGE
                        && attack.skill != ThunderBreaker.ENERGY_CHARGE && player.getMp() < attackEffect.getMpCon()) {
                    AutobanFactory.MPCON.addPoint(player.getAutobanManager(), "Skill: " + attack.skill + "; Player MP: " + player.getMp() + "; MP Needed: " + attackEffect.getMpCon());
                }

                int mobCount = attackEffect.getMobCount();
                if (attack.skill != Cleric.HEAL) {
                    if (player.isAlive()) {
                        if (attack.skill == Aran.BODY_PRESSURE || attack.skill == Marauder.ENERGY_CHARGE || attack.skill == ThunderBreaker.ENERGY_CHARGE) {  // thanks IxianMace for noticing Energy Charge skills refreshing on touch
                            // prevent touch dmg skills refreshing
                        } else if (attack.skill == DawnWarrior.FINAL_ATTACK || attack.skill == WindArcher.FINAL_ATTACK) {
                            // prevent cygnus FA refreshing
                            mobCount = 15;
                        } else if (attack.skill == NightWalker.POISON_BOMB) {// Poison Bomb
                            attackEffect.applyTo(player, new Point(attack.position.x, attack.position.y));
                        } else {
                            attackEffect.applyTo(player);

                            if (attack.skill == Page.FINAL_ATTACK_BW || attack.skill == Page.FINAL_ATTACK_SWORD || attack.skill == Fighter.FINAL_ATTACK_SWORD
                                    || attack.skill == Fighter.FINAL_ATTACK_AXE || attack.skill == Spearman.FINAL_ATTACK_SPEAR || attack.skill == Spearman.FINAL_ATTACK_POLEARM
                                    || attack.skill == Hunter.FINAL_ATTACK || attack.skill == Crossbowman.FINAL_ATTACK) {

                                mobCount = 15;//:(
                            } else if (attack.skill == Aran.HIDDEN_FULL_DOUBLE || attack.skill == Aran.HIDDEN_FULL_TRIPLE || attack.skill == Aran.HIDDEN_OVER_DOUBLE || attack.skill == Aran.HIDDEN_OVER_TRIPLE) {
                                mobCount = 12;
                            }
                        }
                    } else {
                        player.sendPacket(PacketCreator.enableActions());
                    }
                }

                if (attack.numAttacked > mobCount) {
                    AutobanFactory.MOB_COUNT.autoban(player, "Skill: " + attack.skill + "; Count: " + attack.numAttacked + " Max: " + attackEffect.getMobCount());
                    return;
                }
            }
            if (!player.isAlive()) {
                return;
            }

            int totDamage = 0;

            if (attack.skill == ChiefBandit.MESO_EXPLOSION) {
                removeExplodedMesos(map, attack);
            }

            for (Map.Entry<Integer, AttackTarget> target : attack.targets.entrySet()) {
                final Monster monster = map.getMonsterByOid(target.getKey());
                if (monster != null) {
                    double distance = player.getPosition().distanceSq(monster.getPosition());
                    double distanceToDetect = 200000.0;

                    if (attack.ranged) {
                        distanceToDetect += 400000;
                    }

                    if (attack.magic) {
                        distanceToDetect += 200000;
                    }

                    if (player.getJob().isA(Job.ARAN1)) {
                        distanceToDetect += 200000; // Arans have extra range over normal warriors.
                    }

                    if (attack.skill == Aran.COMBO_SMASH || attack.skill == Aran.BODY_PRESSURE) {
                        distanceToDetect += 40000;
                    } else if (attack.skill == Bishop.GENESIS || attack.skill == ILArchMage.BLIZZARD || attack.skill == FPArchMage.METEOR_SHOWER) {
                        distanceToDetect += 275000;
                    } else if (attack.skill == Hero.BRANDISH || attack.skill == DragonKnight.SPEAR_CRUSHER || attack.skill == DragonKnight.POLE_ARM_CRUSHER) {
                        distanceToDetect += 40000;
                    } else if (attack.skill == DragonKnight.DRAGON_ROAR || attack.skill == SuperGM.SUPER_DRAGON_ROAR) {
                        distanceToDetect += 250000;
                    } else if (attack.skill == Shadower.BOOMERANG_STEP) {
                        distanceToDetect += 60000;
                    }

                    if (distance > distanceToDetect) {
                        AutobanFactory.DISTANCE_HACK.alert(player, "Distance Sq to monster: " + distance + " SID: " + attack.skill + " MID: " + monster.getId());
                        monster.refreshMobPosition();
                    }

                    int totDamageToOneMonster = 0;
                    List<Integer> onedList = target.getValue().damageLines();

                    if (attack.magic) { // thanks BHB, Alex (CanIGetaPR) for noticing no immunity status check here
                        if (monster.isBuffed(MonsterStatus.MAGIC_IMMUNITY)) {
                            Collections.fill(onedList, 1);
                        }
                    } else {
                        if (monster.isBuffed(MonsterStatus.WEAPON_IMMUNITY)) {
                            Collections.fill(onedList, 1);
                        }
                    }

                    if (MobId.isDojoBoss(monster.getId())) {
                        if (attack.skill == 1009 || attack.skill == 10001009 || attack.skill == 20001009) {
                            int dmgLimit = (int) Math.ceil(0.3 * monster.getMaxHp());
                            List<Integer> _onedList = new LinkedList<>();
                            for (Integer i : onedList) {
                                _onedList.add(i < dmgLimit ? i : dmgLimit);
                            }

                            onedList = _onedList;
                        }
                    }

                    for (Integer eachd : onedList) {
                        eachd = attackDamageValue(attack.skill, eachd);
                        totDamageToOneMonster += eachd;
                    }
                    totDamage += totDamageToOneMonster;
                    monster.aggroMonsterDamage(player, totDamageToOneMonster);
                    if (player.getBuffedValue(BuffStat.PICKPOCKET) != null && (attack.skill == 0 || attack.skill == Rogue.DOUBLE_STAB || attack.skill == Bandit.SAVAGE_BLOW || attack.skill == ChiefBandit.ASSAULTER || attack.skill == ChiefBandit.BAND_OF_THIEVES || attack.skill == Shadower.ASSASSINATE || attack.skill == Shadower.TAUNT || attack.skill == Shadower.BOOMERANG_STEP)) {
                        Skill pickpocket = SkillFactory.getSkill(ChiefBandit.PICKPOCKET);
                        int picklv = (player.isGM()) ? pickpocket.getMaxLevel() : player.getSkillLevel(pickpocket);
                        if (picklv > 0) {
                            short delay = 0;
                            final int maxmeso = player.getBuffedValue(BuffStat.PICKPOCKET);
                            for (Integer eachd : onedList) {
                                eachd += Integer.MAX_VALUE;

                                if (pickpocket.getEffect(picklv).makeChanceResult()) {
                                    final int eachdf;
                                    if (eachd < 0) {
                                        eachdf = eachd + Integer.MAX_VALUE;
                                    } else {
                                        eachdf = eachd;
                                    }

                                    int meso = Math.min((int) Math.max(((double) eachdf / (double) 20000) * (double) maxmeso, 1), maxmeso);
                                    Point position = new Point((int) (monster.getPosition().getX() + Randomizer.nextInt(100) - 50), (int) (monster.getPosition().getY()));
                                    map.spawnMesoDrop(meso, position, monster, player, true, (byte) 2, delay);
                                    delay += 100;
                                }
                            }
                        }
                    } else if (attack.skill == Marauder.ENERGY_DRAIN || attack.skill == ThunderBreaker.ENERGY_DRAIN || attack.skill == NightWalker.VAMPIRE || attack.skill == Assassin.DRAIN) {
                        player.addHP(Math.min(monster.getMaxHp(), Math.min((int) ((double) totDamage * (double) SkillFactory.getSkill(attack.skill).getEffect(player.getSkillLevel(SkillFactory.getSkill(attack.skill))).getX() / 100.0), player.getCurrentMaxHp() / 2)));
                    } else if (attack.skill == Bandit.STEAL) {
                        Skill steal = SkillFactory.getSkill(Bandit.STEAL);
                        if (monster.getStolen().size() < 1) { // One steal per mob <3
                            if (steal.getEffect(player.getSkillLevel(steal)).makeChanceResult()) {
                                monster.addStolen(0);

                                MonsterInformationProvider mi = MonsterInformationProvider.getInstance();
                                List<Integer> dropPool = mi.retrieveDropPool(monster.getId());
                                if (!dropPool.isEmpty()) {
                                    int rndPool = (int) Math.floor(Math.random() * dropPool.get(dropPool.size() - 1));

                                    int i = 0;
                                    while (rndPool >= dropPool.get(i)) {
                                        i++;
                                    }

                                    List<MonsterDropEntry> toSteal = new ArrayList<>();
                                    toSteal.add(mi.retrieveDrop(monster.getId()).get(i));

                                    map.dropItemsFromMonster(toSteal, player, monster, target.getValue().delay());
                                    monster.addStolen(toSteal.get(0).itemId);
                                }
                            }
                        }
                    } else if (attack.skill == FPArchMage.FIRE_DEMON) {
                        long duration = SECONDS.toMillis(SkillFactory.getSkill(FPArchMage.FIRE_DEMON).getEffect(player.getSkillLevel(SkillFactory.getSkill(FPArchMage.FIRE_DEMON))).getDuration());
                        monster.setTempEffectiveness(Element.ICE, ElementalEffectiveness.WEAK, duration);
                    } else if (attack.skill == ILArchMage.ICE_DEMON) {
                        long duration = SECONDS.toMillis(SkillFactory.getSkill(ILArchMage.ICE_DEMON).getEffect(player.getSkillLevel(SkillFactory.getSkill(ILArchMage.ICE_DEMON))).getDuration());
                        monster.setTempEffectiveness(Element.FIRE, ElementalEffectiveness.WEAK, duration);
                    } else if (attack.skill == Outlaw.HOMING_BEACON || attack.skill == Corsair.BULLSEYE) {
                        StatEffect beacon = SkillFactory.getSkill(attack.skill).getEffect(player.getSkillLevel(attack.skill));
                        beacon.applyBeaconBuff(player, monster.getObjectId());
                    } else if (attack.skill == Outlaw.FLAME_THROWER) {
                        if (!monster.isBoss()) {
                            Skill type = SkillFactory.getSkill(Outlaw.FLAME_THROWER);
                            if (player.getSkillLevel(type) > 0) {
                                StatEffect DoT = type.getEffect(player.getSkillLevel(type));
                                MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.POISON, 1), type, null, false);
                                Skill elementalBoost = SkillFactory.getSkill(Corsair.ELEMENTAL_BOOST);
                                int boostLevel = player.getSkillLevel(elementalBoost);
                                int boostPercent = boostLevel > 0 ? elementalBoost.getEffect(boostLevel).getX() : 0;
                                monster.applyStatus(player, monsterStatusEffect, false, DoT.getDuration(), false,
                                        totDamageToOneMonster, boostPercent);
                            }
                        }
                    }

                    if (player.isAran()) {
                        if (player.getBuffedValue(BuffStat.WK_CHARGE) != null) {
                            Skill snowCharge = SkillFactory.getSkill(Aran.SNOW_CHARGE);
                            if (totDamageToOneMonster > 0) {
                                MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.SPEED, snowCharge.getEffect(player.getSkillLevel(snowCharge)).getX()), snowCharge, null, false);
                                long duration = SECONDS.toMillis(snowCharge.getEffect(player.getSkillLevel(snowCharge)).getY());
                                monster.applyStatus(player, monsterStatusEffect, false, duration);
                            }
                        }
                    }
                    if (player.getBuffedValue(BuffStat.HAMSTRING) != null) {
                        Skill hamstring = SkillFactory.getSkill(Bowmaster.HAMSTRING);
                        if (hamstring.getEffect(player.getSkillLevel(hamstring)).makeChanceResult()) {
                            MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.SPEED, hamstring.getEffect(player.getSkillLevel(hamstring)).getX()), hamstring, null, false);
                            long duration = SECONDS.toMillis(hamstring.getEffect(player.getSkillLevel(hamstring)).getY());
                            monster.applyStatus(player, monsterStatusEffect, false, duration);
                        }
                    }
                    if (player.getBuffedValue(BuffStat.SLOW) != null) {
                        Skill slow = SkillFactory.getSkill(Evan.SLOW);
                        if (slow.getEffect(player.getSkillLevel(slow)).makeChanceResult()) {
                            MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.SPEED, slow.getEffect(player.getSkillLevel(slow)).getX()), slow, null, false);
                            long duration = MINUTES.toMillis(slow.getEffect(player.getSkillLevel(slow)).getY());
                            monster.applyStatus(player, monsterStatusEffect, false, duration);
                        }
                    }
                    if (player.getBuffedValue(BuffStat.BLIND) != null) {
                        Skill blind = SkillFactory.getSkill(Marksman.BLIND);
                        if (blind.getEffect(player.getSkillLevel(blind)).makeChanceResult()) {
                            MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.ACC, blind.getEffect(player.getSkillLevel(blind)).getX()), blind, null, false);
                            long duration = SECONDS.toMillis(blind.getEffect(player.getSkillLevel(blind)).getY());
                            monster.applyStatus(player, monsterStatusEffect, false, duration);
                        }
                    }
                    if (job == 121 || job == 122) {
                        if (job == 122) {
                            for (int charge = 1221003; charge < 1221004; charge++) {
                                Skill chargeSkill = SkillFactory.getSkill(charge);
                                if (player.isBuffFrom(BuffStat.WK_CHARGE, chargeSkill)) {
                                    if (totDamageToOneMonster > 0) {
                                        monster.setTempEffectiveness(Element.HOLY, ElementalEffectiveness.WEAK, chargeSkill.getEffect(player.getSkillLevel(chargeSkill)).getY() * 1000);
                                        break;
                                    }
                                }
                            }
                        }
                    } else if (player.getBuffedValue(BuffStat.COMBO_DRAIN) != null) {
                        Skill skill;
                        if (player.getBuffedValue(BuffStat.COMBO_DRAIN) != null) {
                            skill = SkillFactory.getSkill(21100005);
                            player.addHP(((totDamage * skill.getEffect(player.getSkillLevel(skill)).getX()) / 100));
                        }
                    } else if (job == 412 || job == 422 || job == 1411) {
                        Skill type = SkillFactory.getSkill(player.getJob().getId() == 412 ? 4120005 : (player.getJob().getId() == 1411 ? 14110004 : 4220005));
                        if (player.getSkillLevel(type) > 0) {
                            StatEffect venomEffect = type.getEffect(player.getSkillLevel(type));
                            for (int i = 0; i < attackCount; i++) {
                                if (venomEffect.makeChanceResult()) {
                                    if (monster.getVenomMulti() < 3) {
                                        monster.setVenomMulti((monster.getVenomMulti() + 1));
                                        MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.POISON, 1), type, null, false);
                                        monster.applyStatus(player, monsterStatusEffect, false, venomEffect.getDuration(), true);
                                    }
                                }
                            }
                        }
                    }
                    if (attack.skill != 0) {
                        if (attackEffect.getFixDamage() != -1) {
                            if (totDamageToOneMonster != attackEffect.getFixDamage() && totDamageToOneMonster != 0) {
                                AutobanFactory.FIX_DAMAGE.autoban(player, totDamageToOneMonster + " damage");
                            }

                            int threeSnailsId = player.getJobType() * 10000000 + 1000;
                            if (attack.skill == threeSnailsId) {
                                if (YamlConfig.config.server.USE_ULTRA_THREE_SNAILS) {
                                    int skillLv = player.getSkillLevel(threeSnailsId);

                                    if (skillLv > 0) {
                                        AbstractPlayerInteraction api = player.getAbstractPlayerInteraction();

                                        int shellId = switch (skillLv) {
                                            case 1 -> ItemId.SNAIL_SHELL;
                                            case 2 -> ItemId.BLUE_SNAIL_SHELL;
                                            default -> ItemId.RED_SNAIL_SHELL;
                                        };

                                        if (api.haveItem(shellId, 1)) {
                                            api.gainItem(shellId, (short) -1, false);
                                            totDamageToOneMonster *= player.getLevel();
                                        } else {
                                            player.dropMessage(5, "You have ran out of shells to activate the hidden power of Three Snails.");
                                        }
                                    } else {
                                        totDamageToOneMonster = 0;
                                    }
                                }
                            }
                        }
                    }
                    if (!attack.magic && !attack.ranged && attack.weaponChargeSkill != null && attack.weaponChargeLevel > 0) {
                        WeaponCharge.applyStatus(player, monster, attack.weaponChargeSkill, totDamageToOneMonster,
                                YamlConfig.config.server, () -> Randomizer.nextInt(100));
                    }
                    if (totDamageToOneMonster > 0 && attackEffect != null) {
                        Map<MonsterStatus, Integer> attackEffectStati = attackEffect.getMonsterStati();
                        if (!attackEffectStati.isEmpty()) {
                            if (attackEffect.makeChanceResult()) {
                                monster.applyStatus(player, new MonsterStatusEffect(attackEffectStati, theSkill, null, false), attackEffect.isPoison(), attackEffect.getDuration());
                            }
                        }
                    }
                    if (attack.skill == Paladin.HEAVENS_HAMMER) {
                        if (!monster.isBoss()) {
                            damageMonsterWithSkill(player, map, monster, monster.getHp() - 1, attack.skill, 1777);
                        } else {
                            int HHDmg = (player.calculateMaxBaseDamage(player.getTotalWatk()) * (SkillFactory.getSkill(Paladin.HEAVENS_HAMMER).getEffect(player.getSkillLevel(SkillFactory.getSkill(Paladin.HEAVENS_HAMMER))).getDamage() / 100));
                            damageMonsterWithSkill(player, map, monster, (int) (Math.floor(Math.random() * (HHDmg / 5) + HHDmg * .8)), attack.skill, 1777);
                        }
                    } else if (attack.skill == Aran.COMBO_TEMPEST) {
                        if (!monster.isBoss()) {
                            damageMonsterWithSkill(player, map, monster, monster.getHp(), attack.skill, 0);
                        } else {
                            int TmpDmg = (player.calculateMaxBaseDamage(player.getTotalWatk()) * (SkillFactory.getSkill(Aran.COMBO_TEMPEST).getEffect(player.getSkillLevel(SkillFactory.getSkill(Aran.COMBO_TEMPEST))).getDamage() / 100));
                            damageMonsterWithSkill(player, map, monster, (int) (Math.floor(Math.random() * (TmpDmg / 5) + TmpDmg * .8)), attack.skill, 0);
                        }
                    } else {
                        if (attack.skill == Aran.BODY_PRESSURE) {
                            map.broadcastMessage(PacketCreator.damageMonster(monster.getObjectId(), totDamageToOneMonster));
                        }

                        map.damageMonster(player, monster, totDamageToOneMonster, target.getValue().delay());
                    }
                    if (monster.isBuffed(MonsterStatus.WEAPON_REFLECT) && !attack.magic) {
                        for (MobSkillId msId : monster.getSkills()) {
                            if (msId.type() == MobSkillType.PHYSICAL_AND_MAGIC_COUNTER) {
                                MobSkill toUse = MobSkillFactory.getMobSkillOrThrow(MobSkillType.PHYSICAL_AND_MAGIC_COUNTER, msId.level());
                                player.addHP(-toUse.getX());
                                map.broadcastMessage(player, PacketCreator.damagePlayer(0, monster.getId(), player.getId(), toUse.getX(), 0, 0, false, 0, true, monster.getObjectId(), 0, 0), true);
                            }
                        }
                    }
                    if (monster.isBuffed(MonsterStatus.MAGIC_REFLECT) && attack.magic) {
                        for (MobSkillId msId : monster.getSkills()) {
                            if (msId.type() == MobSkillType.PHYSICAL_AND_MAGIC_COUNTER) {
                                MobSkill toUse = MobSkillFactory.getMobSkillOrThrow(MobSkillType.PHYSICAL_AND_MAGIC_COUNTER, msId.level());
                                player.addHP(-toUse.getY());
                                map.broadcastMessage(player, PacketCreator.damagePlayer(0, monster.getId(), player.getId(), toUse.getY(), 0, 0, false, 0, true, monster.getObjectId(), 0, 0), true);
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    static boolean mortalBlowEligible(boolean boss, int hp, int maxHp, int threshold) {
        return !boss && hp > 0 && maxHp > 0 && threshold > 0
                && (long) hp * 100 <= (long) maxHp * threshold;
    }

    static int attackDamageValue(int skillId, int damage) {
        if (damage >= 0) {
            return damage;
        }
        return skillId == Marksman.SNIPE ? damage & Integer.MAX_VALUE : damage + Integer.MAX_VALUE;
    }

    static long damageCheckMaximum(int skillId, long normalMaximum) {
        return skillId == Ranger.MORTAL_BLOW || skillId == Sniper.MORTAL_BLOW
                ? HIGH_DAMAGE_CAP : normalMaximum;
    }

    private static void damageMonsterWithSkill(final Character attacker, final MapleMap map, final Monster monster,
                                               final int damage, int skillid, int fixedTime) {
        int animationTime;

        if (fixedTime == 0) {
            animationTime = SkillFactory.getSkill(skillid).getAnimationTime();
        } else {
            animationTime = fixedTime;
        }

        if (animationTime > 0) { // be sure to only use LIMITED ATTACKS with animation time here
            TimerManager.getInstance().schedule(() -> {
                map.broadcastMessage(PacketCreator.damageMonster(monster.getObjectId(), damage), monster.getPosition());
                map.damageMonster(attacker, monster, damage);
            }, animationTime);
        } else {
            map.broadcastMessage(PacketCreator.damageMonster(monster.getObjectId(), damage), monster.getPosition());
            map.damageMonster(attacker, monster, damage);
        }
    }

    protected AttackInfo parseDamage(InPacket p, Character chr, boolean ranged, boolean magic) {
        //2C 00 00 01 91 A1 12 00 A5 57 62 FC E2 75 99 10 00 47 80 01 04 01 C6 CC 02 DD FF 5F 00
        AttackInfo ret = new AttackInfo();
        p.readByte();
        ret.numAttackedAndDamage = p.readByte();
        ret.numAttacked = (ret.numAttackedAndDamage >>> 4) & 0xF;
        ret.numDamage = ret.numAttackedAndDamage & 0xF;
        ret.targets = new HashMap<>();
        ret.skill = p.readInt();
        ret.ranged = ranged;
        ret.magic = magic;
        ret.weaponChargeEffect = chr.getBuffEffect(BuffStat.WK_CHARGE);
        if (ret.weaponChargeEffect != null) {
            ret.weaponChargeStart = chr.getBuffedStarttime(BuffStat.WK_CHARGE);
            ret.weaponChargeSkill = SkillFactory.getSkill(ret.weaponChargeEffect.getSourceId());
            if (ret.weaponChargeSkill != null) {
                ret.weaponChargeLevel = chr.getSkillLevel(ret.weaponChargeSkill);
            }
        }

        if (ret.skill > 0) {
            ret.skilllevel = chr.getSkillLevel(ret.skill);
            if (ret.skilllevel == 0 && GameConstants.isPqSkillMap(chr.getMapId()) && GameConstants.isPqSkill(ret.skill)) {
                ret.skilllevel = 1;
            }
        }

        if (ret.skill == Evan.ICE_BREATH || ret.skill == Evan.FIRE_BREATH || ret.skill == FPArchMage.BIG_BANG || ret.skill == ILArchMage.BIG_BANG || ret.skill == Bishop.BIG_BANG || ret.skill == Gunslinger.GRENADE || ret.skill == Brawler.CORKSCREW_BLOW || ret.skill == ThunderBreaker.CORKSCREW_BLOW || ret.skill == NightWalker.POISON_BOMB) {
            ret.charge = p.readInt();
        } else {
            ret.charge = 0;
        }

        p.skip(8);
        ret.display = p.readByte();
        ret.direction = p.readByte();
        ret.stance = p.readByte();
        if (ret.skill == ChiefBandit.MESO_EXPLOSION) {
            return parseMesoExplosion(p, ret);
        }

        if (ranged) {
            p.readByte();
            ret.speed = p.readByte();
            p.readByte();
            ret.rangedirection = p.readByte();
            p.skip(7);
            if (ret.skill == Bowmaster.HURRICANE || ret.skill == Marksman.PIERCING_ARROW || ret.skill == Corsair.RAPID_FIRE || ret.skill == WindArcher.HURRICANE) {
                p.skip(4);
            }
        } else {
            p.readByte();
            ret.speed = p.readByte();
            p.skip(4);
        }

        // Find the base damage to base futher calculations on.
        // Several skills have their own formula in this section.
        long calcDmgMax;
        int totalWatk = chr.getTotalWatk();
        int totalMagic = chr.getTotalMagic();
        Integer echoAttack = chr.getBuffedValue(BuffStat.ECHO_OF_HERO);
        if (echoAttack != null) {
            int echoPercent = Math.max(0, Math.min(100, echoAttack));
            totalWatk += totalWatk * echoPercent / 100;
            totalMagic += totalMagic * echoPercent / 100;
        }

        if (magic && ret.skill != 0) {   // thanks onechord for noticing a few false positives stemming from maxdmg as 0
            calcDmgMax = (long) (Math.ceil((totalMagic * Math.ceil(totalMagic / 1000.0) + totalMagic) / 30.0) + Math.ceil(chr.getTotalInt() / 200.0));
        } else if (ret.skill == 4001344 || ret.skill == NightWalker.LUCKY_SEVEN || ret.skill == NightLord.TRIPLE_THROW) {
            calcDmgMax = (long) Math.ceil(chr.getTotalLuk() * 5.0 * totalWatk / 100.0);
        } else if (ret.skill == DragonKnight.DRAGON_ROAR) {
            calcDmgMax = (long) Math.ceil((chr.getTotalStr() * 4.0 + chr.getTotalDex()) * totalWatk / 100.0);
        } else if (ret.skill == NightLord.VENOMOUS_STAR || ret.skill == Shadower.VENOMOUS_STAB) {
            calcDmgMax = (long) (Math.ceil((18.5 * (chr.getTotalStr() + chr.getTotalLuk()) + chr.getTotalDex() * 2) / 100.0) * chr.calculateMaxBaseDamage(totalWatk));
        } else {
            calcDmgMax = chr.calculateMaxBaseDamage(totalWatk);
            if (!magic) {
                calcDmgMax = applyPhysicalStanceMaxDamage(chr, totalWatk, ret.skill, ret.stance, ranged, calcDmgMax);
            }
        }
        double skillDamageMultiplier = 1.0;

        StatEffect effect = null;
        if (ret.skill != 0) {
            Skill skill = SkillFactory.getSkill(ret.skill);
            effect = skill.getEffect(ret.skilllevel);

            if (magic) {
                // Since the skill is magic based, use the magic formula
                if (chr.getJob() == Job.IL_ARCHMAGE || chr.getJob() == Job.IL_MAGE) {
                    int skillLvl = chr.getSkillLevel(ILMage.ELEMENT_AMPLIFICATION);
                    if (skillLvl > 0) {
                        calcDmgMax = calcDmgMax * SkillFactory.getSkill(ILMage.ELEMENT_AMPLIFICATION).getEffect(skillLvl).getY() / 100;
                    }
                } else if (chr.getJob() == Job.FP_ARCHMAGE || chr.getJob() == Job.FP_MAGE) {
                    int skillLvl = chr.getSkillLevel(FPMage.ELEMENT_AMPLIFICATION);
                    if (skillLvl > 0) {
                        calcDmgMax = calcDmgMax * SkillFactory.getSkill(FPMage.ELEMENT_AMPLIFICATION).getEffect(skillLvl).getY() / 100;
                    }
                } else if (chr.getJob() == Job.BLAZEWIZARD3 || chr.getJob() == Job.BLAZEWIZARD4) {
                    int skillLvl = chr.getSkillLevel(BlazeWizard.ELEMENT_AMPLIFICATION);
                    if (skillLvl > 0) {
                        calcDmgMax = calcDmgMax * SkillFactory.getSkill(BlazeWizard.ELEMENT_AMPLIFICATION).getEffect(skillLvl).getY() / 100;
                    }
                } else if (chr.getJob() == Job.EVAN7 || chr.getJob() == Job.EVAN8 || chr.getJob() == Job.EVAN9 || chr.getJob() == Job.EVAN10) {
                    int skillLvl = chr.getSkillLevel(Evan.MAGIC_AMPLIFICATION);
                    if (skillLvl > 0) {
                        calcDmgMax = calcDmgMax * SkillFactory.getSkill(Evan.MAGIC_AMPLIFICATION).getEffect(skillLvl).getY() / 100;
                    }
                }

                if (ret.skill == Cleric.HEAL) {
                    calcDmgMax = calculateHealUndeadMaxDamage(chr, ret.numAttacked, totalMagic);
                    ret.speed = 7;
                } else {
                    skillDamageMultiplier *= Math.max(0, effect.getMatk());
                }
            } else if (ret.skill == Hermit.SHADOW_MESO) {
                // Shadow Meso also has its own formula
                calcDmgMax = effect.getMoneyCon() * 10;
                calcDmgMax = (int) Math.floor(calcDmgMax * 1.5);
            } else {
                int damagePercent = effect.getDamage();
                if (ret.skill == WhiteKnight.CHARGE_BLOW) {
                    int advancedLevel = chr.getSkillLevel(Paladin.ADVANCED_CHARGE);
                    if (advancedLevel > 0) {
                        damagePercent = SkillFactory.getSkill(Paladin.ADVANCED_CHARGE).getEffect(advancedLevel).getDamage();
                    }
                }
                skillDamageMultiplier *= Math.max(0, damagePercent) / 100.0;
            }
        }

        Integer comboBuff = chr.getBuffedValue(BuffStat.COMBO);
        if (comboBuff != null && comboBuff > 0) {
            boolean dawnWarrior = chr.getJob().isA(Job.DAWNWARRIOR1);
            int comboSkillId = dawnWarrior ? DawnWarrior.COMBO : Crusader.COMBO;
            int advancedComboSkillId = dawnWarrior ? DawnWarrior.ADVANCED_COMBO : Hero.ADVANCED_COMBO;
            boolean gmAtThirdJob = chr.isGM() && chr.getJob() == Job.DAWNWARRIOR3;
            boolean advancedComboAvailable = chr.getSkillLevel(advancedComboSkillId) > 0
                    && (chr.getJob().isA(Job.HERO) || chr.getJob().isA(Job.DAWNWARRIOR3))
                    && !gmAtThirdJob;
            int selectedComboSkillId = comboBuff > 6 && advancedComboAvailable
                    ? advancedComboSkillId : comboSkillId;
            Skill comboSkill = SkillFactory.getSkill(selectedComboSkillId);
            int comboLevel = chr.getSkillLevel(comboSkill);
            if (comboLevel <= 0 && chr.isGM()) {
                comboLevel = comboSkill.getMaxLevel();
            }
            if (comboLevel > 0) {
                int orbs = Math.max(1, comboBuff - 1);
                double comboMultiplier = Math.max(100, comboSkill.getEffect(comboLevel).getDamage()) / 100.0;
                if (orbs <= 5) {
                    comboMultiplier += Math.max(0, (orbs - 1) * comboLevel / 6) / 100.0;
                } else {
                    comboMultiplier += 0.20 + (orbs - 5) * 0.04;
                }
                skillDamageMultiplier *= comboMultiplier;
            }

            if (GameConstants.isFinisherSkill(ret.skill)) {
                // Finisher skills do more damage based on how many orbs the player has.
                int orbs = comboBuff - 1;
                if (orbs == 2) {
                    skillDamageMultiplier *= 1.2;
                } else if (orbs == 3) {
                    skillDamageMultiplier *= 1.54;
                } else if (orbs == 4) {
                    skillDamageMultiplier *= 2;
                } else if (orbs >= 5) {
                    skillDamageMultiplier *= 2.5;
                }
            }
        }

        int bonusDmgBuff = 100;
        for (PlayerBuffValueHolder pbvh : chr.getAllBuffs()) {
            if (pbvh.effect.getBuffSourceId() == Marauder.ENERGY_CHARGE
                    || pbvh.effect.getBuffSourceId() == ThunderBreaker.ENERGY_CHARGE) {
                continue;
            }
            if (pbvh.effect.getBuffSourceId() == Beginner.ECHO_OF_HERO
                    || pbvh.effect.getBuffSourceId() == Noblesse.ECHO_OF_HERO
                    || pbvh.effect.getBuffSourceId() == Legend.ECHO_OF_HERO
                    || pbvh.effect.getBuffSourceId() == Evan.ECHO_OF_HERO) {
                continue;
            }
            if (pbvh.effect.getWatk() != 0 || pbvh.effect.getMatk() != 0) {
                continue;
            }
            int bonusDmg = pbvh.effect.getDamage() - 100;
            bonusDmgBuff += bonusDmg;
        }

        if (bonusDmgBuff != 100) {
            float dmgBuff = bonusDmgBuff / 100.0f;
            calcDmgMax = (long) Math.ceil(calcDmgMax * dmgBuff);
        }

        Skill berserk = SkillFactory.getSkill(DarkKnight.BERSERK);
        int berserkLevel = chr.getSkillLevel(berserk);
        if (chr.getJob() == Job.DARKKNIGHT && berserkLevel > 0) {
            StatEffect berserkEffect = berserk.getEffect(berserkLevel);
            if ((long) chr.getHp() * 100 <= (long) chr.getCurrentMaxHp() * berserkEffect.getX()) {
                calcDmgMax += calcDmgMax * Math.max(0, berserkEffect.getDamage()) / 100;
            }
        }

        if (chr.getMapId() >= MapId.ARAN_TUTORIAL_START && chr.getMapId() <= MapId.ARAN_TUTORIAL_MAX) {
            calcDmgMax += 80000; // Aran Tutorial.
        }

        boolean sharpEyes = !magic && chr.getBuffedValue(BuffStat.SHARP_EYES) != null;

        Integer shadowPartnerValue = chr.getBuffedValue(BuffStat.SHADOWPARTNER);
        boolean shadowPartner = shadowPartnerValue != null;
        int shadowPartnerPercent = shadowPartner ? Math.max(0, Math.min(100, shadowPartnerValue)) : 0;

        if (ret.skill != 0) {
            int fixed = ret.getAttackEffect(chr, SkillFactory.getSkill(ret.skill)).getFixDamage();
            if (fixed > 0) {
                calcDmgMax = fixed;
                skillDamageMultiplier = 1.0;
            }
        }
        for (int i = 0; i < ret.numAttacked; i++) {
            int oid = p.readInt();
            p.skip(4);
            Point curPos = p.readPos();
            Point nextPos = p.readPos();
            short delay = p.readShort();
            List<Integer> damageLines = new ArrayList<>();
            final Monster monster = chr.getMap().getMonsterByOid(oid);
            long targetMaxDamage = calcDmgMax;
            double chargeDamageMultiplier = 1.0;
            Element chargeElement = null;
            boolean chargeImmune = false;
            if (ret.weaponChargeSkill != null) {
                int sourceId = ret.weaponChargeSkill.getId();
                int chargeLevel = ret.weaponChargeLevel;
                chargeElement = weaponChargeElement(sourceId);
                if (!magic && chargeElement != null && chargeLevel > 0) {
                    StatEffect chargeEffect = ret.weaponChargeEffect;
                    chargeDamageMultiplier = Math.max(0, chargeEffect.getDamage()) / 100.0;
                    if (monster != null) {
                        ElementalEffectiveness effectiveness = monster.getElementalEffectiveness(chargeElement);
                        if (effectiveness == ElementalEffectiveness.WEAK || effectiveness == ElementalEffectiveness.STRONG) {
                            double multiplier = WeaponCharge.damageEffectiveness(chargeElement, chargeLevel, effectiveness);
                            targetMaxDamage = (long) Math.floor(targetMaxDamage * multiplier);
                        } else if (effectiveness == ElementalEffectiveness.IMMUNE) {
                            targetMaxDamage = 1;
                            chargeImmune = true;
                        }
                    }
                }
            }

            if (ret.skill != 0) {
                Skill skill = SkillFactory.getSkill(ret.skill);
                boolean resetMagicElement = magic && chr.getBuffedValue(BuffStat.ELEMENTAL_RESET) != null;
                if (skill.getElement() != Element.NEUTRAL && skill.getElement() != chargeElement && !resetMagicElement) {
                    // The skill has an element effect, so we need to factor that in.
                    if (monster != null) {
                        ElementalEffectiveness eff = monster.getElementalEffectiveness(skill.getElement());
                        if (eff == ElementalEffectiveness.WEAK) {
                            targetMaxDamage *= 1.5;
                        } else if (eff == ElementalEffectiveness.STRONG) {
                            targetMaxDamage *= 0.5;
                        } else if (eff == ElementalEffectiveness.IMMUNE) {
                            targetMaxDamage = 1;
                        }
                    }
                }
                if (ret.skill == FPWizard.POISON_BREATH || ret.skill == FPMage.POISON_MIST || ret.skill == FPArchMage.FIRE_DEMON || ret.skill == ILArchMage.ICE_DEMON) {
                    if (monster != null) {
                        // Turns out poison is completely server side, so I don't know why I added this. >.<
                        //calcDmgMax = monster.getHp() / (70 - chr.getSkillLevel(skill));
                    }
                } else if (ret.skill == Hermit.SHADOW_WEB) {
                    if (monster != null) {
                        targetMaxDamage = monster.getMaxHp() / Math.max(1, 50 - chr.getSkillLevel(skill));
                    }
                } else if (ret.skill == Hermit.SHADOW_MESO) {
                    if (monster != null) {
                        monster.debuffMob(Hermit.SHADOW_MESO);
                    }
                }
            }

            if (monster != null && ret.skill != Marksman.SNIPE
                    && (effect == null || effect.getFixDamage() <= 0)) {
                if (magic && monster.isBuffed(MonsterStatus.MAGIC_IMMUNITY)
                        || !magic && monster.isBuffed(MonsterStatus.WEAPON_IMMUNITY)) {
                    targetMaxDamage = 1;
                } else {
                    targetMaxDamage = applyTargetDefense(targetMaxDamage, chr, monster, magic);
                }
            }
            long targetMaxAfterDefense = targetMaxDamage;
            double totalSkillMultiplier = skillDamageMultiplier * chargeDamageMultiplier;
            targetMaxDamage = (long) Math.floor(targetMaxAfterDefense * totalSkillMultiplier);

            for (int j = 0; j < ret.numDamage; j++) {
                int damage = p.readInt();
                if (chargeImmune) {
                    damage = damage == 0 ? 0 : 1;
                }
                long clampedBaseDamage = Math.max(1, Math.min(99_999, targetMaxDamage));
                CriticalDamage critical = !magic ? criticalMultiplier(chr, monster, sharpEyes)
                        : new CriticalDamage(false, 1.0);
                boolean canCritThisTarget = critical.canCrit();
                // Arrow Bomb reports its impact target and splash targets as distinct mob entries;
                // bound each target's own critical line instead of inheriting the impact result.
                boolean canCritThisLine = canCritThisTarget;
                boolean shadowPartnerLine = shadowPartner && j >= ret.numDamage / 2;
                int hitIndex = shadowPartnerLine ? j - ret.numDamage / 2 : j;
                long criticalBaseDamage = canCritThisLine
                        ? Math.max(1, Math.min(99_999, (long) Math.floor(targetMaxAfterDefense
                        * (totalSkillMultiplier + critical.multiplier() - 1.0))))
                        : clampedBaseDamage;
                double afterModifier = skillAfterModifier(ret.skill, i, hitIndex);
                long hitDmgMax = Math.max(0, (long) Math.floor(clampedBaseDamage * afterModifier));
                long maxWithCrit = Math.max(0, (long) Math.floor(criticalBaseDamage * afterModifier));
                if (shadowPartnerLine) {
                    hitDmgMax = hitDmgMax * shadowPartnerPercent / 100;
                    maxWithCrit = maxWithCrit * shadowPartnerPercent / 100;
                }

                if (ret.skill == Marksman.SNIPE) {
                    hitDmgMax = HIGH_DAMAGE_CAP;
                    maxWithCrit = HIGH_DAMAGE_CAP;
                } else if (ret.skill == Beginner.BAMBOO_RAIN || ret.skill == Noblesse.BAMBOO_RAIN || ret.skill == Evan.BAMBOO_THRUST || ret.skill == Legend.BAMBOO_THRUST) {
                    hitDmgMax = 82569000; // 30% of Max HP of strongest Dojo boss
                    maxWithCrit = hitDmgMax;
                }
                hitDmgMax = damageCheckMaximum(ret.skill, hitDmgMax);
                maxWithCrit = damageCheckMaximum(ret.skill, maxWithCrit);

                // Warn if the damage is over 1.5x what we calculated above.
                if (damage > maxWithCrit * 1.5) {
                    AutobanFactory.DAMAGE_HACK.alert(chr, "DMG: " + damage + " MaxDMG: " + maxWithCrit + " SID: " + ret.skill + " MobID: " + (monster != null ? monster.getId() : "null") + " Map: " + chr.getMap().getMapName() + " (" + chr.getMapId() + ")");
                }

                // Add a ab point if its over 5x what we calculated.
                if (damage > maxWithCrit * 5) {
                    AutobanFactory.DAMAGE_HACK.addPoint(chr.getAutobanManager(), "DMG: " + damage + " MaxDMG: " + maxWithCrit + " SID: " + ret.skill + " MobID: " + (monster != null ? monster.getId() : "null") + " Map: " + chr.getMap().getMapName() + " (" + chr.getMapId() + ")");
                }

                if ((ret.skill == Marksman.SNIPE && damage > 0) || (canCritThisLine && damage > hitDmgMax)) {
                    // If the skill is a crit, inverse the damage to make it show up on clients.
                    damage = -Integer.MAX_VALUE + damage - 1;
                }

                if(effect != null) {
                    int maxattack = Math.max(effect.getBulletCount(), effect.getAttackCount());
                    if (shadowPartner) {
                        maxattack = maxattack * 2;
                    }
                    if (ret.numDamage > maxattack) {
                        AutobanFactory.DAMAGE_HACK.addPoint(chr.getAutobanManager(), "Too many lines: " + ret.numDamage + " Max lines: " + maxattack + " SID: " + ret.skill + " MobID: " + (monster != null ? monster.getId() : "null") + " Map: " + chr.getMap().getMapName() + " (" + chr.getMapId() + ")");
                    }
                }

                damageLines.add(damage);
            }
            if (ret.skill != Corsair.RAPID_FIRE || ret.skill != Aran.HIDDEN_FULL_DOUBLE || ret.skill != Aran.HIDDEN_FULL_TRIPLE || ret.skill != Aran.HIDDEN_OVER_DOUBLE || ret.skill != Aran.HIDDEN_OVER_TRIPLE) {
                p.skip(4);
            }
            ret.targets.put(oid, new AttackTarget(delay, damageLines));
        }
        if (ret.skill == NightWalker.POISON_BOMB) { // Poison Bomb
            p.skip(4);
            ret.position.setLocation(p.readShort(), p.readShort());
        }
        return ret;
    }

    private static double skillAfterModifier(int skillId, int targetIndex, int hitIndex) {
        if (skillId == Crossbowman.IRON_ARROW) {
            return Math.pow(0.9, targetIndex);
        }
        if (skillId == Marksman.PIERCING_ARROW) {
            return Math.pow(1.2, targetIndex);
        }
        if (skillId == ILArchMage.CHAIN_LIGHTNING) {
            return Math.pow(0.7, targetIndex);
        }
        if (skillId == Buccaneer.ENERGY_ORB) {
            return Math.pow(2.0 / 3.0, targetIndex);
        }
        if ((skillId == Buccaneer.BARRAGE || skillId == ThunderBreaker.BARRAGE) && hitIndex >= 4) {
            return Math.pow(2.0, hitIndex - 3);
        }
        return 1.0;
    }

    private static Element weaponChargeElement(int sourceId) {
        if (sourceId == WhiteKnight.BW_FIRE_CHARGE || sourceId == WhiteKnight.SWORD_FIRE_CHARGE) {
            return Element.FIRE;
        }
        if (sourceId == WhiteKnight.BW_ICE_CHARGE || sourceId == WhiteKnight.SWORD_ICE_CHARGE) {
            return Element.ICE;
        }
        if (sourceId == WhiteKnight.BW_LIT_CHARGE || sourceId == WhiteKnight.SWORD_LIT_CHARGE
                || sourceId == ThunderBreaker.LIGHTNING_CHARGE) {
            return Element.LIGHTING;
        }
        if (sourceId == Paladin.BW_HOLY_CHARGE || sourceId == Paladin.SWORD_HOLY_CHARGE
                || sourceId == DawnWarrior.SOUL_CHARGE) {
            return Element.HOLY;
        }
        return null;
    }

    private static long applyPhysicalStanceMaxDamage(Character chr, int watk, int skillId, int stance,
                                                      boolean ranged, long fallback) {
        Item weapon = chr.getInventory(InventoryType.EQUIPPED).getItem((short) -11);
        if (weapon == null) {
            return fallback;
        }
        WeaponType type = ItemInformationProvider.getInstance().getWeaponType(weapon.getItemId());
        if (chr.getJob().isA(Job.THIEF) && type == WeaponType.DAGGER_OTHER) {
            type = WeaponType.DAGGER_THIEVES;
        }
        double str = chr.getTotalStr();
        double dex = chr.getTotalDex();
        double luk = chr.getTotalLuk();
        double attackFactor = watk / 100.0;

        if (skillId == Hunter.POWER_KNOCKBACK || skillId == Crossbowman.POWER_KNOCKBACK) {
            return (long) Math.ceil((dex * 3.4 + str) * attackFactor / 1.5);
        }
        if (skillId == 1_311_006) {
            return (long) Math.ceil((str * 4.0 + dex) * attackFactor);
        }
        if (!ranged && type == WeaponType.CLAW) {
            return (long) Math.ceil((luk + str + dex) * attackFactor / 1.5);
        }

        boolean stab = stance >= 15 && stance <= 20;
        double weaponMultiplier = switch (type) {
            case GENERAL1H_SWING, GENERAL1H_STAB -> stab ? 3.2 : 4.4;
            case GENERAL2H_SWING, GENERAL2H_STAB -> stab ? 3.4 : 4.8;
            case POLE_ARM_SWING, POLE_ARM_STAB -> stab ? 3.0 : 5.0;
            case SPEAR_SWING, SPEAR_STAB -> stab ? 5.0 : 3.0;
            default -> -1.0;
        };
        if (weaponMultiplier < 0) {
            return fallback;
        }
        double mainStat = str;
        double secondaryStat = dex;
        if (type == WeaponType.BOW || type == WeaponType.CROSSBOW || type == WeaponType.GUN) {
            mainStat = dex;
            secondaryStat = str;
        } else if (type == WeaponType.CLAW || type == WeaponType.DAGGER_THIEVES) {
            mainStat = luk;
            secondaryStat = dex + str;
        }
        return (long) Math.ceil((weaponMultiplier * mainStat + secondaryStat) * attackFactor);
    }

    private static long applyTargetDefense(long damage, Character attacker, Monster target, boolean magic) {
        MonsterStatus flatStatus = magic ? MonsterStatus.MDEF : MonsterStatus.WDEF;
        MonsterStatus upStatus = magic ? MonsterStatus.MAGIC_DEFENSE_UP : MonsterStatus.WEAPON_DEFENSE_UP;
        long defense = magic ? target.getStats().getMDDamage() : target.getStats().getPDDamage();
        MonsterStatusEffect flatEffect = target.getStati(flatStatus);
        if (flatEffect != null) {
            defense += flatEffect.getStati().getOrDefault(flatStatus, 0);
        }
        MonsterStatusEffect upEffect = target.getStati(upStatus);
        if (upEffect != null) {
            defense = defense * Math.max(0, upEffect.getStati().getOrDefault(upStatus, 100)) / 100;
        }
        defense = Math.max(0, defense);

        int levelDifference = Math.max(0, target.getLevel() - attacker.getLevel());
        double levelFactor = magic ? 1.0 : Math.max(0, 1.0 - 0.01 * levelDifference);
        double defenseFactor = magic ? 0.5 * (1.0 + 0.01 * levelDifference) : 0.5;
        return Math.max(0, (long) Math.floor(damage * levelFactor - defense * defenseFactor));
    }

    private record CriticalDamage(boolean canCrit, double multiplier) {}

    private static CriticalDamage criticalMultiplier(Character attacker, Monster target, boolean sharpEyes) {
        double multiplier = 1.0;
        boolean canCrit = false;
        int[] passiveSkills = {Archer.CRITICAL_SHOT, WindArcher.CRITICAL_SHOT, Assassin.CRITICAL_THROW,
                NightWalker.CRITICAL_THROW, ThunderBreaker.CRITICAL_PUNCH, Aran.COMBO_CRITICAL};
        for (int skillId : passiveSkills) {
            Skill skill = SkillFactory.getSkill(skillId);
            int level = attacker.getSkillLevel(skill);
            if (level <= 0) {
                continue;
            }
            StatEffect effect = skill.getEffect(level);
            if (effect.getProp() > 0) {
                canCrit = true;
                multiplier = Math.max(multiplier, Math.max(100, effect.getDamage()) / 100.0);
            }
        }

        Integer sharpEyesValue = sharpEyes ? attacker.getBuffedValue(BuffStat.SHARP_EYES) : null;
        if (sharpEyesValue != null) {
            int encoded = sharpEyesValue;
            int chance = (encoded >>> 8) & 0xFF;
            int damage = encoded & 0xFF;
            canCrit |= chance > 0;
            multiplier += Math.max(0, damage) / 100.0;
        }

        Skill stunMastery = SkillFactory.getSkill(Marauder.STUN_MASTERY);
        int masteryLevel = attacker.getSkillLevel(stunMastery);
        if (target != null && target.isBuffed(MonsterStatus.STUN) && masteryLevel > 0) {
            StatEffect effect = stunMastery.getEffect(masteryLevel);
            if (effect.getProp() > 0) {
                canCrit = true;
                multiplier += Math.max(0, effect.getDamage() / 100.0 - 1.0) + (sharpEyesValue != null ? 1.0 : 0.0);
            }
        }
        return new CriticalDamage(canCrit, Math.max(1.0, multiplier));
    }

    private static long calculateHealUndeadMaxDamage(Character caster, int reportedUndeadTargets, int totalMagic) {
        int characters = 1; // The caster always reserves one of the six shared Heal slots.
        int partyId = caster.getPartyId();
        if (partyId >= 0) {
            for (Character member : caster.getMap().getCharacters()) {
                if (member.getId() != caster.getId() && member.isAlive() && member.getPartyId() == partyId
                        && member.getPosition().distanceSq(caster.getPosition()) <= 160_000.0) {
                    characters++;
                }
            }
        }
        characters = Math.min(6, characters);
        int undead = Math.min(Math.max(0, reportedUndeadTargets), Math.max(0, 6 - characters));
        int totalTargets = Math.max(2, characters + undead);
        double recoveryRate = caster.getMap().getRecovery() / 100.0;
        double lowPool = ((caster.getTotalInt() * 0.1 + caster.getTotalLuk()) / 1000.0 + 2.5)
                * totalMagic * recoveryRate;
        double highPool = ((caster.getTotalInt() * 1.2 + caster.getTotalLuk()) / 1000.0 + 2.5)
                * totalMagic * recoveryRate;
        double factor = (1.0 + 0.5 * (totalTargets - 1)) / totalTargets / 1.5;
        long minimumEndpoint = Math.max(0, (long) Math.ceil(lowPool * factor));
        long maximumEndpoint = Math.max(minimumEndpoint, (long) Math.ceil(highPool * factor));
        return maximumEndpoint;
    }

    private AttackInfo parseMesoExplosion(InPacket p, AttackInfo attackInfo) {
        p.skip(6);

        Map<Integer, List<Integer>> targetDamage = new HashMap<>();
        for (int i = 0; i < attackInfo.numAttacked; i++) {
            int mobOid = p.readInt();
            p.skip(4);
            Point curPos = p.readPos();
            Point nextPos = p.readPos();
            int damageLines = p.readByte();
            List<Integer> allDamageNumbers = new ArrayList<>();
            for (int j = 0; j < damageLines; j++) {
                int damage = p.readInt();
                allDamageNumbers.add(damage);
            }
            p.skip(4);
            targetDamage.put(mobOid, allDamageNumbers);
        }

        p.skip(4);

        List<Integer> explodedMesos = new ArrayList<>();
        int explodedMesoCount = p.readByte();
        for (int j = 0; j < explodedMesoCount; j++) {
            int mesoOid = p.readInt();
            p.skip(1);
            explodedMesos.add(mesoOid);
        }
        attackInfo.explodedMesos = explodedMesos;

        final short attackDelay = p.readShort();
        attackInfo.attackDelay = attackDelay;

        Map<Integer, AttackTarget> targets = new HashMap<>();
        targetDamage.forEach((id, damage) -> targets.put(id, new AttackTarget(attackDelay, damage)));
        attackInfo.targets = targets;
        return attackInfo;
    }

    private void removeExplodedMesos(MapleMap map, AttackInfo attack) {
        int index = 0;
        for (Integer mesoId : attack.explodedMesos) {
            MapObject mapobject = map.getMapObject(mesoId);
            if (!(mapobject instanceof MapItem mapItem)) {
                return;
            }
            if (mapItem.getMeso() == 0) {
                return;
            }

            mapItem.lockItem();
            try {
                if (mapItem.isPickedUp()) {
                    return;
                }
                int delay = attack.attackDelay + (index++ % 5) * EXPLODED_MESO_SPREAD_DELAY;
                delay = Math.min(delay, EXPLODED_MESO_MAX_DELAY);
                map.pickItemDrop(PacketCreator.removeExplodedMesoFromMap(mapItem.getObjectId(), (short) delay), mapItem);
            } finally {
                mapItem.unlockItem();
            }
        }
    }
}
