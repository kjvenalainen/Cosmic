package net.server.channel.handlers;

import client.BuffStat;
import client.Character;
import client.Client;
import client.Skill;
import client.SkillFactory;
import client.Job;
import client.status.MonsterStatus;
import client.status.MonsterStatusEffect;
import config.YamlConfig;
import constants.skills.Paladin;
import constants.skills.WhiteKnight;
import net.packet.InPacket;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import server.StatEffect;
import server.maps.MapleMap;
import server.life.Element;
import server.life.ElementalEffectiveness;
import server.life.Monster;

import java.awt.Point;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChargedBlowHandlerTest {
    @Test
    void unchargedBlowIsRejectedBeforeBroadcastOrDamage() {
        CloseRangeDamageHandler handler = spy(new CloseRangeDamageHandler());
        Client client = mock(Client.class);
        Character player = mock(Character.class);
        InPacket packet = mock(InPacket.class);
        AbstractDealDamageHandler.AttackInfo attack = new AbstractDealDamageHandler.AttackInfo();
        attack.skill = WhiteKnight.CHARGE_BLOW;
        when(client.getPlayer()).thenReturn(player);
        doReturn(attack).when(handler).parseDamage(packet, player, false, false);
        handler.handlePacket(packet, client);
        verify(handler, never()).applyAttack(any(), any(), anyInt());
        verify(client).sendPacket(any());
    }

    @Test
    void normalAndChargedBlowApplyChargeStatusAndBlowStunsSeparately() {
        int previous = YamlConfig.config.server.WK_ICE_STATUS_CHANCE;
        YamlConfig.config.server.WK_ICE_STATUS_CHANCE = 100;
        try {
            for (boolean chargedBlow : new boolean[]{false, true}) {
                CloseRangeDamageHandler handler = new CloseRangeDamageHandler();
                Character player = mock(Character.class);
                MapleMap map = mock(MapleMap.class);
                Monster mob = mock(Monster.class);
                Skill chargeSkill = mock(Skill.class), blowSkill = mock(Skill.class);
                StatEffect blow = mock(StatEffect.class);
                AbstractDealDamageHandler.AttackInfo attack = spy(new AbstractDealDamageHandler.AttackInfo());
                attack.skill = chargedBlow ? WhiteKnight.CHARGE_BLOW : 0;
                attack.numAttacked = 1;
                attack.targets = Map.of(42, new AbstractDealDamageHandler.AttackTarget((short) 0, List.of(100)));
                attack.weaponChargeSkill = chargeSkill;
                attack.weaponChargeLevel = 1;
                when(player.getMap()).thenReturn(map);
                when(player.getBuffedValue(any())).thenReturn(null);
                when(player.getJob()).thenReturn(Job.WHITEKNIGHT);
                when(player.isAlive()).thenReturn(true);
                when(player.getPosition()).thenReturn(new Point());
                when(mob.getPosition()).thenReturn(new Point());
                when(map.getMonsterByOid(42)).thenReturn(mob);
                when(chargeSkill.getId()).thenReturn(WhiteKnight.SWORD_ICE_CHARGE);
                when(mob.getElementalEffectiveness(Element.ICE)).thenReturn(ElementalEffectiveness.NORMAL);
                when(blow.getMobCount()).thenReturn(6);
                when(blow.getFixDamage()).thenReturn(-1);
                when(blow.getMonsterStati()).thenReturn(Map.of(MonsterStatus.STUN, 1));
                when(blow.makeChanceResult()).thenReturn(true);
                if (chargedBlow) doReturn(blow).when(attack).getAttackEffect(eq(player), any());
                try (MockedStatic<SkillFactory> skills = mockStatic(SkillFactory.class)) {
                    skills.when(() -> SkillFactory.getSkill(WhiteKnight.CHARGE_BLOW)).thenReturn(blowSkill);
                    handler.applyAttack(attack, player, 1);
                }
                verify(mob).applyStatus(eq(player), argThat(s -> s.getSkill() == chargeSkill && s.getStati().containsKey(MonsterStatus.FREEZE)), eq(false), anyLong(), eq(false), eq(100), eq(0));
                if (chargedBlow) verify(mob).applyStatus(eq(player), argThat(s -> s.getSkill() == blowSkill && s.getStati().containsKey(MonsterStatus.STUN)), eq(false), anyLong());
                verify(map).damageMonster(player, mob, 100, (short) 0);
            }
        } finally {
            YamlConfig.config.server.WK_ICE_STATUS_CHANCE = previous;
        }
    }
    @Test
    void emptyAndTargetedSwingsResolveBeforeConsumption() {
        for (int targetCount : new int[]{0, 1}) runSwing(targetCount, 0, false, false);
    }

    @Test
    void advancedChargeCanAlwaysRetainAtItsMaximumChance() {
        runSwing(0, 100, true, false);
        runSwing(1, 100, true, false);
    }

    @Test
    void replacementDuringResolutionIsNotConsumed() {
        runSwing(1, 0, true, true);
    }

    private void runSwing(int targetCount, int retentionChance, boolean retained, boolean replace) {
        CloseRangeDamageHandler handler = spy(new CloseRangeDamageHandler());
        Client client = mock(Client.class);
        Character player = mock(Character.class);
        MapleMap map = mock(MapleMap.class);
        InPacket packet = mock(InPacket.class);
        StatEffect charge = mock(StatEffect.class), blow = mock(StatEffect.class), advanced = mock(StatEffect.class);
        Skill skill = mock(Skill.class);
        AbstractDealDamageHandler.AttackInfo attack = spy(new AbstractDealDamageHandler.AttackInfo());
        attack.skill = WhiteKnight.CHARGE_BLOW;
        attack.numAttacked = targetCount;
        attack.targets = new HashMap<>();
        attack.weaponChargeEffect = charge;
        attack.weaponChargeStart = 42L;
        when(client.getPlayer()).thenReturn(player);
        when(player.getMap()).thenReturn(map);
        when(player.getBuffEffect(BuffStat.WK_CHARGE)).thenReturn(charge);
        when(player.getBuffedStarttime(BuffStat.WK_CHARGE)).thenReturn(42L);
        when(player.getSkillLevel(Paladin.ADVANCED_CHARGE)).thenReturn(retentionChance > 0 ? 1 : 0);
        when(skill.getEffect(anyInt())).thenReturn(advanced);
        when(advanced.getX()).thenReturn(retentionChance);
        when(blow.getAttackCount()).thenReturn(1);
        doReturn(attack).when(handler).parseDamage(packet, player, false, false);
        doReturn(blow).when(attack).getAttackEffect(eq(player), any());
        doAnswer(invocation -> {
            if (replace) when(player.getBuffedStarttime(BuffStat.WK_CHARGE)).thenReturn(43L);
            return null;
        }).when(handler).applyAttack(attack, player, 1);
        try (MockedStatic<SkillFactory> skills = mockStatic(SkillFactory.class)) {
            skills.when(() -> SkillFactory.getSkill(anyInt())).thenReturn(skill);
            handler.handlePacket(packet, client);
        }
        InOrder order = inOrder(handler, player);
        order.verify(handler).applyAttack(attack, player, 1);
        if (retained) verify(player, never()).cancelEffectFromBuffStat(BuffStat.WK_CHARGE);
        else order.verify(player).cancelEffectFromBuffStat(BuffStat.WK_CHARGE);
    }
}
