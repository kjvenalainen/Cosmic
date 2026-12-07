package client.inventory.manipulator;

import client.BuffStat;
import client.Character;
import client.Client;
import client.inventory.Equip;
import client.inventory.Inventory;
import client.inventory.InventoryType;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class WeaponChargeEquipmentTest {
    @Test
    void removingEquippedWeaponCancelsCharge() {
        Character player = mock(Character.class);
        Client client = mock(Client.class);
        Inventory bag = mock(Inventory.class), equipped = mock(Inventory.class);
        when(client.getPlayer()).thenReturn(player);
        when(player.getInventory(InventoryType.EQUIP)).thenReturn(bag);
        when(player.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        Equip weapon = mock(Equip.class);
        when(weapon.getRingId()).thenReturn(-1);
        when(weapon.copy()).thenReturn(weapon);
        when(weapon.getInventoryType()).thenReturn(InventoryType.EQUIP);
        when(equipped.getItem((short) -11)).thenReturn(weapon);
        InventoryManipulator.unequip(client, (short) -11, (short) 1);
        verify(player).cancelEffectFromBuffStat(BuffStat.WK_CHARGE);
    }
}
