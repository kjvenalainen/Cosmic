package net.server.channel.handlers;

import org.junit.jupiter.api.Test;
import constants.skills.Marksman;
import client.Character;
import client.Job;
import client.Skill;
import client.SkillFactory;
import client.inventory.Inventory;
import client.inventory.InventoryType;
import net.packet.InPacket;
import org.mockito.MockedStatic;
import server.StatEffect;
import server.life.Element;
import server.maps.MapleMap;

import java.awt.Point;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class SnipeDamageTest {
    @Test
    void packetDamageIsPreserved() {
        Character player = mock(Character.class);
        InPacket packet = mock(InPacket.class);
        Skill skill = mock(Skill.class);
        StatEffect effect = mock(StatEffect.class);
        when(packet.readByte()).thenReturn((byte) 0, (byte) 0x11);
        when(packet.readInt()).thenReturn(Marksman.SNIPE, 42, 123_456);
        when(packet.readPos()).thenReturn(new Point());
        when(player.getJob()).thenReturn(Job.MARKSMAN);
        when(player.getSkillLevel(Marksman.SNIPE)).thenReturn(1);
        when(player.getSkillLevel(skill)).thenReturn((byte) 1);
        when(player.getBuffedValue(any())).thenReturn(null);
        when(player.getAllBuffs()).thenReturn(List.of());
        when(player.getMap()).thenReturn(mock(MapleMap.class));
        when(player.getInventory(InventoryType.EQUIPPED)).thenReturn(mock(Inventory.class));
        when(skill.getEffect(1)).thenReturn(effect);
        when(skill.getElement()).thenReturn(Element.NEUTRAL);
        when(effect.getFixDamage()).thenReturn(-1);
        when(effect.getAttackCount()).thenReturn(1);
        when(effect.getBulletCount()).thenReturn((short) 1);
        try (MockedStatic<SkillFactory> skills = mockStatic(SkillFactory.class)) {
            skills.when(() -> SkillFactory.getSkill(Marksman.SNIPE)).thenReturn(skill);
            AbstractDealDamageHandler.AttackInfo attack = new RangedAttackHandler().parseDamage(packet, player, true, false);
            int line = attack.targets.get(42).damageLines().get(0);
            assertEquals(123_456, AbstractDealDamageHandler.attackDamageValue(Marksman.SNIPE, line));
        }
    }

    @Test
    void snipeCriticalLinePreservesClientDamage() {
        for (int damage : new int[]{1, 123_456, AbstractDealDamageHandler.HIGH_DAMAGE_CAP}) {
            int encoded = Integer.MIN_VALUE + damage;
            assertEquals(damage, AbstractDealDamageHandler.attackDamageValue(Marksman.SNIPE, encoded));
        }
        assertEquals(0, AbstractDealDamageHandler.attackDamageValue(Marksman.SNIPE, 0));
    }
}
