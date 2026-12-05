package client;

import constants.game.GameConstants;

/** Rules for Cassandra's Explorer job switch. */
public final class ExplorerJobSwitch {
    private static final int[] BRANCHES = {110, 120, 130, 210, 220, 230, 310, 320, 410, 420, 510, 520};

    private ExplorerJobSwitch() {
    }

    public static int stage(Job job) {
        if (job == null) {
            return 0;
        }
        int id = job.getId();
        for (int branch : BRANCHES) {
            if (id >= branch && id <= branch + 2) {
                return id - branch + 2;
            }
        }
        return 0;
    }

    public static int cost(int stage) {
        return switch (stage) {
            case 2 -> 500_000;
            case 3 -> 1_000_000;
            case 4 -> 5_000_000;
            default -> 0;
        };
    }

    public static Job target(int branch, int stage) {
        for (int candidate : BRANCHES) {
            if (candidate == branch && stage >= 2 && stage <= 4) {
                return Job.getById(branch + stage - 2);
            }
        }
        return null;
    }

    public static int skillPoints(int level, Job target, int stage) {
        int firstJobLevel = target.isA(Job.MAGICIAN) ? 8 : 10;
        return 3 * (level - firstJobLevel) + GameConstants.getChangeJobSpUpgrade(stage);
    }
}
