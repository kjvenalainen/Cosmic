package net.server.channel.handlers;

import client.Character;
import client.Job;
import client.Skill;
import client.SkillFactory;
import constants.skills.Ranger;
import constants.skills.Sniper;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import server.StatEffect;
import server.life.Monster;
import server.maps.MapleMap;

import java.awt.Point;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MortalBlowHandlerTest {
    @Test
    void antiCheatUsesSkillDamageCapWithoutChangingOtherSkills() {
        assertEquals(AbstractDealDamageHandler.HIGH_DAMAGE_CAP, AbstractDealDamageHandler.damageCheckMaximum(Ranger.MORTAL_BLOW, 100));
        assertEquals(AbstractDealDamageHandler.HIGH_DAMAGE_CAP, AbstractDealDamageHandler.damageCheckMaximum(Sniper.MORTAL_BLOW, 100));
        assertEquals(100, AbstractDealDamageHandler.damageCheckMaximum(0, 100));
    }

    @Test
    void originalHitDoesNotIndependentlyRollOrDealFollowupDamage() {
        Character player = mock(Character.class);
        MapleMap map = mock(MapleMap.class);
        Monster monster = mock(Monster.class);
        AbstractDealDamageHandler.AttackInfo attack = new AbstractDealDamageHandler.AttackInfo();
        attack.ranged = true;
        attack.numAttacked = 1;
        attack.targets = Map.of(42, new AbstractDealDamageHandler.AttackTarget((short) 0, List.of(20)));
        when(player.getMap()).thenReturn(map);
        when(player.getJob()).thenReturn(Job.RANGER);
        when(player.isAlive()).thenReturn(true);
        when(player.getBuffedValue(any())).thenReturn(null);
        when(player.getPosition()).thenReturn(new Point());
        when(monster.getPosition()).thenReturn(new Point());
        when(monster.getHp()).thenReturn(60);
        when(monster.getMaxHp()).thenReturn(100);
        when(map.getMonsterByOid(42)).thenReturn(monster);
        new RangedAttackHandler().applyAttack(attack, player, 1);
        verify(map).damageMonster(player, monster, 20, (short) 0);
        verify(map, times(1)).damageMonster(eq(player), eq(monster), anyInt(), anyShort());
    }

    @Test
    void usesExactHpAndAvoidsOverflow() {
        assertTrue(AbstractDealDamageHandler.mortalBlowEligible(false, 50, 100, 50));
        assertFalse(AbstractDealDamageHandler.mortalBlowEligible(false, 51, 101, 50));
        assertTrue(AbstractDealDamageHandler.mortalBlowEligible(false, 50, 101, 50));
        assertTrue(AbstractDealDamageHandler.mortalBlowEligible(false, 1_000_000_000, 2_000_000_000, 50));
        assertFalse(AbstractDealDamageHandler.mortalBlowEligible(true, 1, 100, 50));
        assertFalse(AbstractDealDamageHandler.mortalBlowEligible(false, 0, 100, 50));
    }

    @Test
    void clientFollowupDealsReportedDamageOnlyToEligibleTarget() {
        for (int hp : new int[]{51, 50, 1_000_000_000}) {
            for (boolean boss : new boolean[]{false, true}) {
                Character player = mock(Character.class);
                MapleMap map = mock(MapleMap.class);
                Monster monster = mock(Monster.class);
                Skill skill = mock(Skill.class);
                StatEffect effect = mock(StatEffect.class);
                AbstractDealDamageHandler.AttackInfo attack = spy(new AbstractDealDamageHandler.AttackInfo());
                attack.skill = Ranger.MORTAL_BLOW;
                attack.ranged = true;
                attack.numAttacked = 1;
                attack.numDamage = 1;
                attack.targets = Map.of(42, new AbstractDealDamageHandler.AttackTarget((short) 7, List.of(123_456)));
                when(player.getMap()).thenReturn(map);
                when(player.getJob()).thenReturn(Job.RANGER);
                when(player.isAlive()).thenReturn(true);
                when(map.getMonsterByOid(42)).thenReturn(monster);
                when(monster.getHp()).thenReturn(hp);
                when(monster.getMaxHp()).thenReturn(hp == 1_000_000_000 ? 2_000_000_000 : 100);
                when(monster.isBoss()).thenReturn(boss);
                when(effect.getX()).thenReturn(50);
                doReturn(effect).when(attack).getAttackEffect(player, skill);
                try (MockedStatic<SkillFactory> skills = mockStatic(SkillFactory.class)) {
                    skills.when(() -> SkillFactory.getSkill(Ranger.MORTAL_BLOW)).thenReturn(skill);
                    new RangedAttackHandler().applyAttack(attack, player, 1);
                }
                if (hp != 51 && !boss) {
                    verify(map).damageMonster(player, monster, 123_456, (short) 7);
                } else {
                    verify(map, never()).damageMonster(eq(player), eq(monster), anyInt(), anyShort());
                }
            }
        }
    }
}
