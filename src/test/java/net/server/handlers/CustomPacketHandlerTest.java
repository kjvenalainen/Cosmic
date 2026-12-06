package net.server.handlers;

import client.Character;
import client.Client;
import net.packet.InPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import testutil.Packets;

import java.nio.charset.StandardCharsets;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomPacketHandlerTest {
    @Mock
    private Client client;

    @Mock
    private Character character;

    private final CustomPacketHandler handler = new CustomPacketHandler();

    @Test
    void enablesPostReductionDamageForExactCapabilityPacket() {
        when(client.getPlayer()).thenReturn(character);
        InPacket packet = Packets.buildInPacket(out -> out.writeBytes(
                "COSMIC:DAMAGE:POST_REDUCTION:1".getBytes(StandardCharsets.US_ASCII)));

        handler.handlePacket(packet, client);

        verify(client).enablePostReductionDamageCapability();
    }

    @Test
    void ignoresUnknownCapabilityPacketsForNonGmClients() {
        when(client.getPlayer()).thenReturn(character);
        InPacket packet = Packets.buildInPacket(out -> out.writeBytes(
                "COSMIC:DAMAGE:POST_REDUCTION:2".getBytes(StandardCharsets.US_ASCII)));

        handler.handlePacket(packet, client);

        verify(client, never()).enablePostReductionDamageCapability();
        verify(client, never()).sendPacket(org.mockito.ArgumentMatchers.any());
    }
}
