package io.github.sirionero.mycar.shizuku;

import android.view.MotionEvent;
import android.view.Surface;

interface IShizukuDisplayService {
    void destroy() = 16777114;
    int createDisplay(in Surface surface, int width, int height, int dpi) = 1;
    void setDisplaySurface(int displayId, in Surface surface) = 2;
    void resizeDisplay(int displayId, int width, int height, int dpi) = 3;
    void releaseDisplay(int displayId) = 4;
    boolean launchPackage(String packageName, int displayId) = 5;
    boolean injectMotion(in MotionEvent event, int displayId) = 6;
    boolean injectKey(int keyCode, int displayId) = 7;
    String lastError() = 8;
    boolean launchUri(String packageName, String uri, int displayId) = 9;
}
