package io.github.lynlioss.klang.test;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.os.SystemClock;
import org.json.JSONException;
import org.json.JSONObject;

/** A fixed, public HTTPS response served only by the instrumentation APK. */
public final class FixtureSource extends Service {
    private static final String AUDIO = "https://raw.githubusercontent.com/androidx/media/"
            + "8c6678b657ede1e7883fc164ef73ed483c7796c3/libraries/test_data/src/test/assets/media/mp4/sample_audio_only_15s.mp4";
    @Override public IBinder onBind(Intent intent) {
        return new Messenger(new Handler(Looper.getMainLooper(), request -> {
            if (request.what == 20 && request.replyTo != null) {
                Bundle data = new Bundle();
                data.putString("token", request.getData().getString("token"));
                data.putString("json", "{\"url\":\"" + AUDIO + "\",\"cacheKey\":\"media3-15s-v1\"}");
                Message reply = Message.obtain(null, 10);
                reply.setData(data);
                try {
                    String json = request.getData().getString("json");
                    if (new JSONObject(json).getJSONObject("args").optBoolean("playbackDiagnostics")) {
                        long startedAt = SystemClock.elapsedRealtime();
                        sendStep(request, startedAt, false);
                        sendStep(request, startedAt, true);
                    }
                    request.replyTo.send(reply);
                } catch (RemoteException | JSONException ignored) { }
            }
            return true;
        })).getBinder();
    }

    private static void sendStep(Message request, long startedAt, boolean finished) throws RemoteException {
        Bundle step = new Bundle();
        step.putString("stage", "direct_player");
        step.putInt("stepId", 1);
        step.putLong("startMs", startedAt);
        if (finished) {
            step.putLong("durationMs", SystemClock.elapsedRealtime() - startedAt);
            step.putString("result", "ok");
        }
        Message reply = Message.obtain(null, 11);
        reply.getData().putString("token", request.getData().getString("token"));
        reply.getData().putBundle("diagnostic", step);
        request.replyTo.send(reply);
    }
}
