package it.scacchiera.lievitati;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Dopo un riavvio del telefono gli avvisi vanno rimessi. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) { Alarms.restore(c); }
}
