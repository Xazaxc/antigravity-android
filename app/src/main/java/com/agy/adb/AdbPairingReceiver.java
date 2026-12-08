package com.agy.adb;

import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

public final class AdbPairingReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        AdbPairingManager mgr = AdbPairingManager.getInstance(context);
        if (AdbPairingManager.ACTION_PAIR_STOP.equals(action)) {
            mgr.stopPairing();
            return;
        }
        if (AdbPairingManager.ACTION_PAIR_SUBMIT.equals(action)) {
            Bundle results = RemoteInput.getResultsFromIntent(intent);
            if (results != null) {
                CharSequence code = results.getCharSequence(AdbPairingManager.EXTRA_PAIRING_CODE);
                if (code != null) {
                    mgr.handlePairingCode(code.toString());
                }
            }
        }
    }
}
