package server;

import client.Character;
import client.Skill;
import client.status.MonsterStatus;
import client.status.MonsterStatusEffect;
import config.ServerConfig;
import constants.skills.WhiteKnight;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import server.life.Element;
import server.life.ElementalEffectiveness;
import server.life.Monster;
import server.life.MonsterStats;
import server.maps.MapleMap;
import net.packet.Packet;
import net.server.channel.Channel;
import net.server.services.task.channel.MobStatusService;
import net.server.services.type.ChannelServices;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WeaponChargeStatusTest {
    @Test
    void fireRegistersRealMonsterDotAndBroadcastsLegacyStatusAndCancellation() {
        MonsterStats stats = new MonsterStats();
        stats.hp = 1000;
        Monster mob = new Monster(100100, stats);
        MapleMap map = mock(MapleMap.class);
        Channel channel = mock(Channel.class);
        MobStatusService service = mock(MobStatusService.class);
        Character player = mock(Character.class);
        Skill skill = mock(Skill.class);
        mob.setMap(map);
        when(map.getChannelServer()).thenReturn(channel);
        when(channel.getServiceAccess(ChannelServices.MOB_STATUS)).thenReturn(service);
        when(player.getMap()).thenReturn(map);
        when(skill.getId()).thenReturn(WhiteKnight.SWORD_FIRE_CHARGE);
        when(skill.getElement()).thenReturn(Element.NEUTRAL);
        assertTrue(WeaponCharge.applyStatus(player, mob, skill, 1000, new ServerConfig(), () -> 0));
        assertEquals(50, mob.getStati(MonsterStatus.POISON).getStati().get(MonsterStatus.POISON));
        ArgumentCaptor<Runnable> cancel = ArgumentCaptor.forClass(Runnable.class);
        ArgumentCaptor<Runnable> tick = ArgumentCaptor.forClass(Runnable.class);
        verify(service).registerMobStatus(anyInt(), any(), cancel.capture(), anyLong(), tick.capture(), eq(1000));
        assertNotNull(tick.getValue());
        ArgumentCaptor<Packet> packets = ArgumentCaptor.forClass(Packet.class);
        verify(map).broadcastMessage(packets.capture(), any());
        ByteBuffer bytes = ByteBuffer.wrap(packets.getValue().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        bytes.position(14); // opcode, object id and eight reserved bytes
        assertEquals(0, bytes.getInt());
        assertEquals(MonsterStatus.POISON.getValue(), bytes.getInt());
        assertEquals(50, bytes.getShort());
        assertEquals(WhiteKnight.SWORD_FIRE_CHARGE, bytes.getInt());
        tick.getValue().run();
        assertEquals(950, mob.getHp());
        cancel.getValue().run();
        assertNull(mob.getStati(MonsterStatus.POISON));
        verify(map, times(2)).broadcastMessage(any(Packet.class), any());
    }
    @Test
    void eachElementRollsAndSendsItsLegacyStatus() {
        int[] ids = {WhiteKnight.SWORD_FIRE_CHARGE, WhiteKnight.BW_ICE_CHARGE, WhiteKnight.SWORD_LIT_CHARGE};
        Element[] elements = {Element.FIRE, Element.ICE, Element.LIGHTING};
        MonsterStatus[] statuses = {MonsterStatus.POISON, MonsterStatus.FREEZE, MonsterStatus.STUN};
        for (int i = 0; i < ids.length; i++) {
            Character player = mock(Character.class);
            Monster mob = mock(Monster.class);
            Skill skill = mock(Skill.class);
            when(skill.getId()).thenReturn(ids[i]);
            when(mob.getElementalEffectiveness(elements[i])).thenReturn(ElementalEffectiveness.NORMAL);
            when(mob.applyStatus(eq(player), any(), eq(false), anyLong(), eq(false), eq(1000), anyInt())).thenReturn(true);
            ServerConfig config = new ServerConfig();
            assertTrue(WeaponCharge.applyStatus(player, mob, skill, 1000, config, () -> 29));
            ArgumentCaptor<MonsterStatusEffect> effect = ArgumentCaptor.forClass(MonsterStatusEffect.class);
            verify(mob).applyStatus(eq(player), effect.capture(), eq(false), eq(i == 0 ? 4000L : 2000L), eq(false), eq(1000), eq(i == 0 ? 5 : 0));
            assertEquals(1, effect.getValue().getStati().get(statuses[i]));
            assertSame(skill, effect.getValue().getSkill());
        }
    }

    @Test
    void rollsAreIndependentAndInvalidTargetsNeverReceiveStatus() {
        Character player = mock(Character.class);
        Skill skill = mock(Skill.class);
        when(skill.getId()).thenReturn(WhiteKnight.SWORD_ICE_CHARGE);
        Monster first = mock(Monster.class), second = mock(Monster.class);
        when(first.getElementalEffectiveness(Element.ICE)).thenReturn(ElementalEffectiveness.NORMAL);
        when(second.getElementalEffectiveness(Element.ICE)).thenReturn(ElementalEffectiveness.WEAK);
        when(first.applyStatus(any(), any(), eq(false), anyLong(), eq(false), anyInt(), anyInt())).thenReturn(true);
        ServerConfig config = new ServerConfig();
        assertTrue(WeaponCharge.applyStatus(player, first, skill, 100, config, () -> 0));
        assertFalse(WeaponCharge.applyStatus(player, second, skill, 100, config, () -> 30));
        assertFalse(WeaponCharge.applyStatus(player, second, skill, 0, config, () -> 0));
        when(second.isBoss()).thenReturn(true);
        assertFalse(WeaponCharge.applyStatus(player, second, skill, 100, config, () -> 0));
        when(second.isBoss()).thenReturn(false);
        when(second.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
        assertFalse(WeaponCharge.applyStatus(player, second, skill, 100, config, () -> 0));
        when(second.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(false);
        for (ElementalEffectiveness resistance : new ElementalEffectiveness[]{ElementalEffectiveness.IMMUNE, ElementalEffectiveness.STRONG, ElementalEffectiveness.NEUTRAL}) {
            when(second.getElementalEffectiveness(Element.ICE)).thenReturn(resistance);
            assertFalse(WeaponCharge.applyStatus(player, second, skill, 100, config, () -> 0));
        }
        verify(second, never()).applyStatus(any(), any(), anyBoolean(), anyLong(), anyBoolean(), anyInt(), anyInt());
    }
}
