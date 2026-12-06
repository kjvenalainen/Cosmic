package client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientDamageContractTest {
    @Test
    void postReductionDamageRequiresSessionOptIn() {
        Client client = Client.createMock();

        assertFalse(client.supportsPostReductionDamage());
        client.enablePostReductionDamageCapability();
        assertTrue(client.supportsPostReductionDamage());
    }

    @Test
    void guardianContactsEnforcePerMonsterCooldownAndRejectReplay() {
        Client client = Client.createMock();
        long firstContact = 1_000_000_000L;

        assertTrue(client.acceptGuardianContact(100, 7, 1000, firstContact));
        assertFalse(client.acceptGuardianContact(100, 7, 1001, firstContact + 499_000_000L));
        assertFalse(client.acceptGuardianContact(100, 7, 1000, firstContact + 500_000_000L));
        assertTrue(client.acceptGuardianContact(100, 7, 1001, firstContact + 500_000_000L));
        assertTrue(client.acceptGuardianContact(100, 8, 1000, firstContact));
        assertTrue(client.acceptGuardianContact(101, 7, 1000, firstContact));
    }

    @Test
    void touchMonsterContactsUseASeparatePerMonsterCooldown() {
        Client client = Client.createMock();
        long firstContact = 2_000_000_000L;

        assertTrue(client.acceptTouchMonsterContact(100, 7, firstContact));
        assertFalse(client.acceptTouchMonsterContact(100, 7, firstContact + 499_000_000L));
        assertTrue(client.acceptTouchMonsterContact(100, 7, firstContact + 500_000_000L));
        assertTrue(client.acceptTouchMonsterContact(100, 8, firstContact + 1));
        assertTrue(client.acceptTouchMonsterContact(101, 7, firstContact + 1));
    }
}
