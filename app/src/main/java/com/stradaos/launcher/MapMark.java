package com.stradaos.launcher;

import android.app.Activity;
import android.os.Bundle;

/** Solo sirve de marca para {@link MapWin#mark}: una tarea vacía cuyo número dice cuál fue la siguiente. Nunca se ve. */
public class MapMark extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        finish();
    }
}
