package de.cloudjah86.xbulkloader;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        ((TextView) findViewById(android.R.id.text1)).setText(R.string.hello);
    }
}
