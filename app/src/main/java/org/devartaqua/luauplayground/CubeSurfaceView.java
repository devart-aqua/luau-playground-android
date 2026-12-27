package org.devartaqua.luauplayground;

import android.content.Context;
import android.opengl.GLSurfaceView;

final class CubeSurfaceView extends GLSurfaceView {
    private final CubeRenderer renderer;

    CubeSurfaceView(Context context) {
        super(context);
        setEGLContextClientVersion(2);
        renderer = new CubeRenderer();
        setRenderer(renderer);
        setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
    }

    void setPartCount(int partCount) {
        renderer.setPartCount(partCount);
    }
}
