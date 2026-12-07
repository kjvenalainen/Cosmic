package server;

import constants.skills.WhiteKnight;
import client.Character;
import client.Skill;
import client.status.MonsterStatus;
import client.status.MonsterStatusEffect;
import config.ServerConfig;
import server.life.Element;
import server.life.ElementalEffectiveness;
import server.life.Monster;
import java.util.Collections;
import java.util.function.IntSupplier;

/** Weapon categories are the item-data categories, not the broader damage-formula types. */
public final class WeaponCharge {
    private WeaponCharge() {}

    public static boolean retainsCharge(int chance, int roll) {
        return roll < Math.max(0, Math.min(100, chance));
    }

    public static double damageEffectiveness(Element element, int level, ElementalEffectiveness effectiveness) {
        boolean holy = element == Element.HOLY;
        return switch (effectiveness) {
            case WEAK -> (holy ? 1.2 : 1.05) + level * 0.015;
            case STRONG -> Math.max(0, (holy ? 0.8 : 0.95) - level * 0.015);
            case IMMUNE -> 0;
            default -> 1;
        };
    }

    public static boolean isWhiteKnightCharge(int skill) {
        return skill >= WhiteKnight.SWORD_FIRE_CHARGE && skill <= WhiteKnight.BW_LIT_CHARGE;
    }

    public static boolean supportsWeapon(int skill, int itemId) {
        int category = itemId / 10000;
        return switch (skill) {
            case WhiteKnight.SWORD_FIRE_CHARGE, WhiteKnight.SWORD_ICE_CHARGE, WhiteKnight.SWORD_LIT_CHARGE -> category == 130 || category == 140;
            case WhiteKnight.BW_FIRE_CHARGE, WhiteKnight.BW_ICE_CHARGE, WhiteKnight.BW_LIT_CHARGE -> category == 132 || category == 142;
            default -> false;
        };
    }

    public static Element element(int skill) {
        return switch (skill) {
            case WhiteKnight.SWORD_FIRE_CHARGE, WhiteKnight.BW_FIRE_CHARGE -> Element.FIRE;
            case WhiteKnight.SWORD_ICE_CHARGE, WhiteKnight.BW_ICE_CHARGE -> Element.ICE;
            case WhiteKnight.SWORD_LIT_CHARGE, WhiteKnight.BW_LIT_CHARGE -> Element.LIGHTING;
            default -> null;
        };
    }

    /** Applies one independently rolled legacy status per target. */
    public static boolean applyStatus(Character player, Monster monster, Skill skill, int damage,
                                      ServerConfig config, IntSupplier roll) {
        Element element = element(skill.getId());
        if (element == null || damage <= 0 || monster.isBoss() || monster.isBuffed(MonsterStatus.WEAPON_IMMUNITY)) {
            return false;
        }
        ElementalEffectiveness effectiveness = monster.getElementalEffectiveness(element);
        if (effectiveness == ElementalEffectiveness.IMMUNE || effectiveness == ElementalEffectiveness.STRONG
                || effectiveness == ElementalEffectiveness.NEUTRAL) {
            return false;
        }
        int chance, duration, value = 1;
        MonsterStatus status;
        if (element == Element.FIRE) {
            chance = config.WK_FIRE_STATUS_CHANCE;
            duration = config.WK_FIRE_STATUS_DURATION_MS;
            status = MonsterStatus.POISON;
            if (config.WK_FIRE_TICK_PERCENT <= 0
                    || (long) damage * config.WK_FIRE_TICK_PERCENT / 100 <= 0) return false;
        } else if (element == Element.ICE) {
            chance = config.WK_ICE_STATUS_CHANCE;
            duration = config.WK_ICE_STATUS_DURATION_MS;
            status = MonsterStatus.FREEZE;
        } else {
            chance = config.WK_THUNDER_STATUS_CHANCE;
            duration = config.WK_THUNDER_STATUS_DURATION_MS;
            status = MonsterStatus.STUN;
        }
        if (duration <= 0 || roll.getAsInt() >= Math.max(0, Math.min(100, chance))) return false;
        MonsterStatusEffect effect = new MonsterStatusEffect(Collections.singletonMap(status, value), skill, null, false);
        return monster.applyStatus(player, effect, false, duration, false, damage,
                element == Element.FIRE ? config.WK_FIRE_TICK_PERCENT : 0);
    }
}
