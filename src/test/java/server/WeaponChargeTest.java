package server;

import constants.skills.WhiteKnight;
import org.junit.jupiter.api.Test;
import server.life.Element;
import server.life.ElementalEffectiveness;

import static org.junit.jupiter.api.Assertions.*;

class WeaponChargeTest {
    @Test
    void allChargeElementsFollowTheClientEffectivenessCurve() {
        for (Element element : new Element[]{Element.FIRE, Element.ICE, Element.LIGHTING}) {
            assertEquals(1.5, WeaponCharge.damageEffectiveness(element, 30, ElementalEffectiveness.WEAK), 0.00001);
            assertEquals(0.5, WeaponCharge.damageEffectiveness(element, 30, ElementalEffectiveness.STRONG), 0.00001);
            assertEquals(1.0, WeaponCharge.damageEffectiveness(element, 30, ElementalEffectiveness.NORMAL), 0.00001);
            assertEquals(0.0, WeaponCharge.damageEffectiveness(element, 30, ElementalEffectiveness.IMMUNE), 0.00001);
        }
    }
    @Test
    void advancedChargeUsesTheAuthoredPercentage() {
        assertFalse(WeaponCharge.retainsCharge(0, 0));
        assertTrue(WeaponCharge.retainsCharge(50, 49));
        assertFalse(WeaponCharge.retainsCharge(50, 50));
        assertTrue(WeaponCharge.retainsCharge(100, 99));
    }
    @Test
    void eachElementRequiresItsOwnWeaponCategory() {
        int[] swords = {WhiteKnight.SWORD_FIRE_CHARGE, WhiteKnight.SWORD_ICE_CHARGE, WhiteKnight.SWORD_LIT_CHARGE};
        int[] blunt = {WhiteKnight.BW_FIRE_CHARGE, WhiteKnight.BW_ICE_CHARGE, WhiteKnight.BW_LIT_CHARGE};
        for (int skill : swords) {
            assertTrue(WeaponCharge.isWhiteKnightCharge(skill));
            assertTrue(WeaponCharge.supportsWeapon(skill, 1302000));
            assertTrue(WeaponCharge.supportsWeapon(skill, 1402000));
            assertFalse(WeaponCharge.supportsWeapon(skill, 1322000));
            assertFalse(WeaponCharge.supportsWeapon(skill, 1312000));
        }
        for (int skill : blunt) {
            assertTrue(WeaponCharge.isWhiteKnightCharge(skill));
            assertTrue(WeaponCharge.supportsWeapon(skill, 1322000));
            assertTrue(WeaponCharge.supportsWeapon(skill, 1422000));
            assertFalse(WeaponCharge.supportsWeapon(skill, 1302000));
            assertFalse(WeaponCharge.supportsWeapon(skill, 1412000));
        }
        assertFalse(WeaponCharge.isWhiteKnightCharge(WhiteKnight.CHARGE_BLOW));
        assertFalse(WeaponCharge.supportsWeapon(WhiteKnight.CHARGE_BLOW, 1302000));
    }
}
