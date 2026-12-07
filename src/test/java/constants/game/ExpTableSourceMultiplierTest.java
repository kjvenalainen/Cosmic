package constants.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpTableSourceMultiplierTest {
    @Test
    void ordinaryMonstersAreAroundSixHundredKillsPerLevelBeforeRates() {
        // WZ base EXP: Klock, Phantom Watch, Grim Phantom Watch, Dreamy Ghost.
        assertKillsNearTarget(70, 270);
        assertKillsNearTarget(95, 2300);
        assertKillsNearTarget(99, 2800);
        assertKillsNearTarget(100, 3200);
    }

    private void assertKillsNearTarget(int level, int monsterExp) {
        double kills = ExpTable.getExpNeededForLevel(level)
                / (monsterExp * ExpTable.getSourceExpMultiplier(level, level));
        assertTrue(kills >= 450 && kills <= 750, "level " + level + ": " + kills);
    }

    @Test
    void multiplierUsesLowerOfPlayerAndSourceLevels() {
        double level50Multiplier = ExpTable.getSourceExpMultiplier(50, 50);
        assertEquals(level50Multiplier, ExpTable.getSourceExpMultiplier(50, 100), 1e-9);
        assertEquals(level50Multiplier, ExpTable.getSourceExpMultiplier(100, 50), 1e-9);
        assertEquals(ExpTable.getSourceExpMultiplier(1, 1), ExpTable.getSourceExpMultiplier(100, 1), 1e-9);
        assertEquals(ExpTable.getSourceExpMultiplier(200, 200), ExpTable.getSourceExpMultiplier(250, 250), 1e-9);
    }

    @Test
    void scalingRemainsPositiveAcrossTheWholeLevelRange() {
        for (int level = 1; level <= 200; level++) {
            assertTrue(ExpTable.getSourceExpMultiplier(level, level) > 0, "level " + level);
        }
    }
}
