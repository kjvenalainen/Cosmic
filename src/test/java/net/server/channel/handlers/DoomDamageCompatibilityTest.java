package net.server.channel.handlers;

import client.Character;
import client.inventory.Inventory;
import client.inventory.InventoryType;
import client.status.MonsterStatus;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import server.life.LifeFactory;
import server.life.MobAttackInfo;
import server.life.Monster;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class DoomDamageCompatibilityTest {
    @Test
    void optedInClientUsesSnailPowerWhileLegacyClientsKeepOriginalPower() throws Exception {
        Character player = mock(Character.class);
        Monster mob = mock(Monster.class);
        Inventory equipped = mock(Inventory.class);
        when(player.isAlive()).thenReturn(true);
        when(player.getBuffedValue(any())).thenReturn(null);
        when(mob.isAlive()).thenReturn(true);
        when(player.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(mob.getPADamage()).thenReturn(250);
        when(mob.isBuffed(MonsterStatus.DOOM)).thenReturn(true);
        Monster snail = mock(Monster.class);
        when(snail.getPADamage()).thenReturn(17);
        Method reconstruct = TakeDamageHandler.class.getDeclaredMethod("reconstructMonsterHit",
                Character.class, Monster.class, MobAttackInfo.class, boolean.class, boolean.class);
        reconstruct.setAccessible(true);
        try (MockedStatic<LifeFactory> factory = mockStatic(LifeFactory.class)) {
            factory.when(() -> LifeFactory.getMonster(100101)).thenReturn(snail);
            assertEquals(16, reconstruct.invoke(null, player, mob, null, false, true));
            assertEquals(249, reconstruct.invoke(null, player, mob, null, false, false));
            when(mob.isBuffed(MonsterStatus.DOOM)).thenReturn(false);
            assertEquals(249, reconstruct.invoke(null, player, mob, null, false, true));
        }
    }
}
