package cn.qsd.tv;

import android.content.Context;
import android.media.*;
import android.os.*;
import android.speech.tts.*;
import android.util.Log;
import java.util.Locale;

final class ReminderAudio {
    private static final String TAG = "QSD-TV";
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer familyAudio, chime;
    private boolean active;
    private TextToSpeech tts;
    private boolean chineseSpeech;
    private int utteranceCounter;
    private String activeUtterance;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocus;
    ReminderAudio(Context context) {
        this.context = context;
        audioManager = context.getSystemService(AudioManager.class);
        tts = new TextToSpeech(context, status -> handler.post(() -> {
            if (tts == null || status != TextToSpeech.SUCCESS) return;
            int result = tts.setLanguage(Locale.SIMPLIFIED_CHINESE);
            chineseSpeech = result >= TextToSpeech.LANG_AVAILABLE && tts.getVoice() != null
                && !tts.getVoice().isNetworkConnectionRequired();
            if (chineseSpeech) {
                tts.setSpeechRate(0.88f);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { Log.i(TAG, "TTS_STARTED=" + id); }
                    @Override public void onDone(String id) { Log.i(TAG, "TTS_DONE=" + id); }
                    @Override public void onError(String id) {
                        handler.post(() -> {
                            if (id.equals(activeUtterance) && active) {
                                Log.w(TAG, "TTS_ERROR=" + id);
                                activeUtterance = null;
                                playChime();
                            }
                        });
                    }
                });
            }
            Log.i(TAG, "TTS_CHINESE_LOCAL=" + chineseSpeech);
        }));
    }

    void playReminder(String name, int type, byte[] clip, boolean sound) {
        active = true;
        AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        audioFocus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes).setOnAudioFocusChangeListener(change -> { if (change == AudioManager.AUDIOFOCUS_LOSS) stop(); }).build();
        int result = audioManager.requestAudioFocus(audioFocus);
        Log.i(TAG, "AUDIO_FOCUS_REQUEST=" + result);
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED || !sound) return;
        if (clip != null) {
            MediaPlayer player = new MediaPlayer();
            familyAudio = player;
            try {
                player.setAudioAttributes(attributes);
                player.setDataSource(new MediaDataSource() {
                    @Override public int readAt(long position, byte[] buffer, int offset, int size) {
                        if (size == 0) return 0;
                        if (position < 0 || position >= clip.length) return -1;
                        int count = Math.min(size, clip.length - (int) position);
                        System.arraycopy(clip, (int) position, buffer, offset, count);
                        return count;
                    }
                    @Override public long getSize() { return clip.length; }
                    @Override public void close() { }
                });
                player.setOnPreparedListener(ready -> {
                    if (familyAudio != ready || !active) return;
                    ready.setLooping(true);
                    ready.start();

                });
                player.setOnErrorListener((failed, what, extra) -> {
                    if (familyAudio == failed) {
                        failed.release();
                        familyAudio = null;
                        if (active) playSpeech(name, type, attributes);
                    }
                    return true;
                });
                player.prepareAsync();
                return;
            } catch (RuntimeException failure) {
                player.release();
                familyAudio = null;
            }
        }
        playSpeech(name, type, attributes);
    }

    private void playSpeech(String name, int type, AudioAttributes attributes) {
        if (chineseSpeech && tts != null) {
            tts.setAudioAttributes(attributes);
            String message = name + new String[]{"来微信语音电话了", "来微信视频电话了", "来电话了"}[type]
                + "，请拿起手机接听。";
            activeUtterance = "preview-" + (++utteranceCounter);
            if (tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, activeUtterance) == TextToSpeech.SUCCESS) {

                return;
            }
            activeUtterance = null;
        }
        playChime();
    }

    private void playChime() {
        chime = MediaPlayer.create(context, R.raw.chime);
        if (chime != null) {
            chime.start();

        }
    }

    void stop() {
        active = false;
        activeUtterance = null;
        if (tts != null) tts.stop();
        if (chime != null) { chime.release(); chime = null; }
        if (familyAudio != null) { familyAudio.release(); familyAudio = null; }
        if (audioFocus != null) { audioManager.abandonAudioFocusRequest(audioFocus); audioFocus = null; Log.i(TAG, "FOCUS_RELEASED"); }
    }

    void release() {
        stop();
        if (tts != null) { tts.shutdown(); tts = null; }
    }
}
