package com.p2s;

import com.p2s.compat.P2SClientNetworkCompat;
import com.p2s.network.C2SSessionActionPayload;
import com.p2s.network.C2SSetSelectionPayload;
import com.p2s.network.C2SToolBridgePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

public final class ClientServerBridge {
    private static boolean missingServerNoticeShown = false;

    private ClientServerBridge() {
    }

    public static void onJoin() {
        missingServerNoticeShown = false;
    }

    public static void onDisconnect() {
        missingServerNoticeShown = false;
    }

    public static boolean hasRequiredServer() {
        return canSendSessionAction() && canUseToolBridge() && canSyncSelection();
    }

    public static boolean canSendSessionAction() {
        return P2SClientNetworkCompat.canSend(C2SSessionActionPayload.class);
    }

    public static boolean canUseToolBridge() {
        return P2SClientNetworkCompat.canSend(C2SToolBridgePayload.class);
    }

    public static boolean canSyncSelection() {
        return P2SClientNetworkCompat.canSend(C2SSetSelectionPayload.class);
    }

    public static boolean sendSessionAction(String action, String payload) {
        if (!canSendSessionAction()) {
            notifyMissingServer();
            return false;
        }
        P2SClientNetworkCompat.send(new C2SSessionActionPayload(action == null ? "" : action, payload == null ? "" : payload));
        return true;
    }

    public static boolean sendSelection(int pointIndex, BlockPos pos) {
        if (!canSyncSelection()) {
            notifyMissingServer();
            return false;
        }
        P2SClientNetworkCompat.send(new C2SSetSelectionPayload(pointIndex, pos));
        return true;
    }

    public static IllegalStateException missingServerException() {
        notifyMissingServer();
        return new IllegalStateException(P2SI18n.tr("message.p2s.multiplayer.requires_client_and_server").getString());
    }

    public static void notifyMissingServer() {
        if (missingServerNoticeShown) {
            return;
        }
        missingServerNoticeShown = true;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
            String message = P2SI18n.tr("message.p2s.multiplayer.requires_client_and_server").getString();
            ClientSessionState.addSystemMessage(message);
            ClientSessionState.setStatus("error");
        });
    }
}
