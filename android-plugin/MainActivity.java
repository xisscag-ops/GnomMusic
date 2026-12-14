package com.musicgnom.app;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(SystemVolumePlugin.class);
        registerPlugin(LocalMediaScannerPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
