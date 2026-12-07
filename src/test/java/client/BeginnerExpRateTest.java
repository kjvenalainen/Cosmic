package client;

import org.junit.jupiter.api.Test;
import server.quest.Quest;
import server.quest.actions.ExpAction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class BeginnerExpRateTest {
    @Test
    void beginnerJobsUseOriginalRatesAndQuestExp() {
        for (Job job : new Job[]{Job.BEGINNER, Job.NOBLESSE, Job.LEGEND, Job.EVAN}) {
            Character player = mock(Character.class);
            when(player.getJob()).thenReturn(job);
            when(player.hasNoviceExpRate()).thenCallRealMethod();
            when(player.getExpRate()).thenCallRealMethod();
            when(player.getQuestExpRate()).thenCallRealMethod();

            assertTrue(player.hasNoviceExpRate(), job.toString());
            assertEquals(1, player.getExpRate());
            assertEquals(1, player.getQuestExpRate());
            ExpAction.runAction(player, 150, mock(Quest.class));
            verify(player).gainExp(150, true, true);
        }
    }

    @Test
    void advancedJobsDoNotUseBeginnerRates() {
        Character player = mock(Character.class);
        when(player.getJob()).thenReturn(Job.MAGICIAN);
        when(player.hasNoviceExpRate()).thenCallRealMethod();
        assertFalse(player.hasNoviceExpRate());
    }
}
