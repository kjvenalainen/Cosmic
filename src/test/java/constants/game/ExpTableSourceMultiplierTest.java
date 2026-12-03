package constants.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpTableSourceMultiplierTest {
    @Test
    void adjustedExpGrowsLinearlyFromLevelTen() {
        assertEquals(3.0, ExpTable.getSourceExpMultiplier(9, 9), 1e-9);
        assertEquals(3.0, ExpTable.getSourceExpMultiplier(10, 10), 1e-9);
        assertEquals(36.0, ExpTable.getSourceExpMultiplier(50, 50), 1e-9);

        double levelTen = ExpTable.getExpNeededForLevel(10) / 3.0;
        double levelFifty = ExpTable.getExpNeededForLevel(50) / 36.0;
        for (int level = 10; level <= 200; level++) {
            double adjusted = ExpTable.getExpNeededForLevel(level)
                    / ExpTable.getSourceExpMultiplier(level, level);
            assertEquals(levelTen + (level - 10) * (levelFifty - levelTen) / 40.0, adjusted, 1e-6);
        }
        assertTrue(ExpTable.getSourceExpMultiplier(100, 100) > ExpTable.getSourceExpMultiplier(50, 50));
    }

    @Test
    void multiplierUsesLowerOfPlayerAndSourceLevels() {
        double level50Multiplier = ExpTable.getSourceExpMultiplier(50, 50);
        assertEquals(level50Multiplier, ExpTable.getSourceExpMultiplier(50, 100), 1e-9);
        assertEquals(level50Multiplier, ExpTable.getSourceExpMultiplier(100, 50), 1e-9);
        assertEquals(3.0, ExpTable.getSourceExpMultiplier(100, 1), 1e-9);
    }
}
