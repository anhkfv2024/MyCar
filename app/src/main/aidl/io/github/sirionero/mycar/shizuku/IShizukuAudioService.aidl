package io.github.sirionero.mycar.shizuku;

import android.os.ParcelFileDescriptor;

interface IShizukuAudioService {
    void destroy() = 16777114;
    /**
     * Starts PCM capture under Shizuku's shell UID (2000).
     * mode: 1 = AudioPolicy (falls back to REMOTE_SUBMIX if rejected), 2 = REMOTE_SUBMIX.
     * Returns the read end of a pipe streaming 16-bit PCM, or null on failure.
     */
    ParcelFileDescriptor start(int mode, int sampleRate, int channels) = 1;
    void stop() = 2;
    String activeMode() = 3;
    String lastError() = 4;
    /**
     * Starts a separate AudioPolicy capture pipe for navigation guidance & assistant usages.
     * Returns null if AudioPolicy is not active or the ROM rejects a second mix.
     */
    ParcelFileDescriptor startGuidance(int sampleRate, int channels) = 5;
    void stopGuidance() = 6;
}
