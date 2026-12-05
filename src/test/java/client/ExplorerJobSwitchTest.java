package client;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExplorerJobSwitchTest {
    @Test
    void onlyExplorerAdvancementsQualify() {
        assertEquals(0, ExplorerJobSwitch.stage(Job.BEGINNER));
        assertEquals(0, ExplorerJobSwitch.stage(Job.MAGICIAN));
        assertEquals(0, ExplorerJobSwitch.stage(Job.DAWNWARRIOR2));
        assertEquals(0, ExplorerJobSwitch.stage(Job.ARAN3));
        assertEquals(0, ExplorerJobSwitch.stage(Job.EVAN10));
        assertEquals(2, ExplorerJobSwitch.stage(Job.SPEARMAN));
        assertEquals(3, ExplorerJobSwitch.stage(Job.IL_MAGE));
        assertEquals(4, ExplorerJobSwitch.stage(Job.SHADOWER));
    }

    @Test
    void branchesKeepTheCurrentAdvancement() {
        int[] branches = {110, 120, 130, 210, 220, 230, 310, 320, 410, 420, 510, 520};
        for (int branch : branches) {
            for (int stage = 2; stage <= 4; stage++) {
                Job target = ExplorerJobSwitch.target(branch, stage);
                assertNotNull(target);
                assertEquals(stage, ExplorerJobSwitch.stage(target));
            }
        }
        assertEquals(Job.HUNTER, ExplorerJobSwitch.target(310, 2));
        assertEquals(Job.HERMIT, ExplorerJobSwitch.target(410, 3));
        assertNull(ExplorerJobSwitch.target(100, 2));
        assertNull(ExplorerJobSwitch.target(110, 1));
    }

    @Test
    void feesAndSkillPointsFollowAdvancementAndFirstJobLevel() {
        assertEquals(500_000, ExplorerJobSwitch.cost(2));
        assertEquals(1_000_000, ExplorerJobSwitch.cost(3));
        assertEquals(5_000_000, ExplorerJobSwitch.cost(4));
        assertEquals(62, ExplorerJobSwitch.skillPoints(30, Job.HUNTER, 2));
        assertEquals(68, ExplorerJobSwitch.skillPoints(30, Job.IL_WIZARD, 2));
        assertEquals(183, ExplorerJobSwitch.skillPoints(70, Job.HERMIT, 3));
        assertEquals(336, ExplorerJobSwitch.skillPoints(120, Job.HERO, 4));
    }

    @Test
    void switchRequiresAndDeductsTheFullFeeBeforeChangingSkillsOrJob() throws Exception {
        Job[] jobs = {Job.SPEARMAN, Job.IL_MAGE, Job.SHADOWER};
        int[] fees = {500_000, 1_000_000, 5_000_000};
        for (int i = 0; i < jobs.length; i++) {
            Character shortOfFee = character(jobs[i], fees[i] - 1);
            assertFalse(shortOfFee.switchExplorerJob(310));
            assertEquals(fees[i] - 1, shortOfFee.getMeso());
            assertEquals(jobs[i], shortOfFee.getJob());
            verify(shortOfFee, never()).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());

            Character exactFee = character(jobs[i], fees[i]);
            Job originalJob = jobs[i];
            doAnswer(invocation -> {
                assertEquals(0, exactFee.getMeso());
                assertEquals(originalJob, exactFee.getJob());
                throw new SwitchReachedSkillReset();
            }).when(exactFee).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
            assertThrows(SwitchReachedSkillReset.class, () -> exactFee.switchExplorerJob(310));
        }
    }

    private static Character character(Job job, int mesos) throws Exception {
        var constructor = Character.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        Character player = spy(constructor.newInstance());
        setField(player, "job", job);
        setField(player, "level", 120);
        setField(player, "mapid", 105040300);
        ((AtomicInteger) getField(player, "meso")).set(mesos);
        doNothing().when(player).sendPacket(any());
        Skill skill = mock(Skill.class);
        when(skill.getId()).thenReturn(1100001);
        @SuppressWarnings("unchecked")
        Map<Skill, Character.SkillEntry> skills = (Map<Skill, Character.SkillEntry>) getField(player, "skills");
        skills.put(skill, new Character.SkillEntry((byte) 1, 0, -1));
        return player;
    }

    private static Object getField(Character player, String name) throws Exception {
        Field field = Character.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(player);
    }

    private static void setField(Character player, String name, Object value) throws Exception {
        Field field = Character.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(player, value);
    }

    private static class SwitchReachedSkillReset extends RuntimeException {
    }
}
