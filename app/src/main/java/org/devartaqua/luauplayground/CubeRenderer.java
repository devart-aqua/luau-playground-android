package org.devartaqua.luauplayground;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

final class CubeRenderer implements GLSurfaceView.Renderer {
    private static final String VERTEX_SHADER =
            "uniform mat4 uMvpMatrix;\n"
                    + "attribute vec4 aPosition;\n"
                    + "void main() { gl_Position = uMvpMatrix * aPosition; }\n";
    private static final String FRAGMENT_SHADER =
            "precision mediump float;\n"
                    + "uniform vec4 uColor;\n"
                    + "void main() { gl_FragColor = uColor; }\n";
    private static final float[] VERTICES = {
            -0.5f, -0.5f, 0.5f,  0.5f, -0.5f, 0.5f,
             0.5f,  0.5f, 0.5f, -0.5f,  0.5f, 0.5f,
            -0.5f, -0.5f,-0.5f, -0.5f,  0.5f,-0.5f,
             0.5f,  0.5f,-0.5f,  0.5f, -0.5f,-0.5f,
            -0.5f,  0.5f,-0.5f, -0.5f,  0.5f, 0.5f,
             0.5f,  0.5f, 0.5f,  0.5f,  0.5f,-0.5f,
            -0.5f, -0.5f,-0.5f,  0.5f, -0.5f,-0.5f,
             0.5f, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f,
             0.5f, -0.5f,-0.5f,  0.5f,  0.5f,-0.5f,
             0.5f,  0.5f, 0.5f,  0.5f, -0.5f, 0.5f,
            -0.5f, -0.5f,-0.5f, -0.5f, -0.5f, 0.5f,
            -0.5f,  0.5f, 0.5f, -0.5f,  0.5f,-0.5f
    };
    private static final short[] INDICES = {
            0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7,
            8, 9,10, 8,10,11,12,13,14,12,14,15,
            16,17,18,16,18,19,20,21,22,20,22,23
    };
    private final FloatBuffer vertexBuffer;
    private final ShortBuffer indexBuffer;
    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] model = new float[16];
    private final float[] modelView = new float[16];
    private final float[] mvp = new float[16];
    private volatile float[] parts = new float[0];
    private volatile float yaw = 0.72f;
    private volatile float pitch = 0.58f;
    private volatile float distance = 12.0f;
    private int program;
    private int positionLocation;
    private int matrixLocation;
    private int colorLocation;

    CubeRenderer() {
        vertexBuffer = ByteBuffer.allocateDirect(VERTICES.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertexBuffer.put(VERTICES).position(0);
        indexBuffer = ByteBuffer.allocateDirect(INDICES.length * 2)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        indexBuffer.put(INDICES).position(0);
    }

    void setParts(float[] value) {
        parts = value.clone();
    }

    void setCamera(float newYaw, float newPitch, float newDistance) {
        yaw = newYaw;
        pitch = Math.max(-1.2f, Math.min(newPitch, 1.2f));
        distance = Math.max(3.0f, Math.min(newDistance, 50.0f));
    }

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        GLES20.glClearColor(0.07f, 0.10f, 0.14f, 1.0f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        positionLocation = GLES20.glGetAttribLocation(program, "aPosition");
        matrixLocation = GLES20.glGetUniformLocation(program, "uMvpMatrix");
        colorLocation = GLES20.glGetUniformLocation(program, "uColor");
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
        float aspect = (float) width / Math.max(1, height);
        Matrix.perspectiveM(projection, 0, 45, aspect, 0.1f, 100);
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        float cameraDistance = distance;
        float cameraPitch = pitch;
        float cameraYaw = yaw;
        float eyeX = cameraDistance * (float) Math.cos(cameraPitch) * (float) Math.sin(cameraYaw);
        float eyeY = cameraDistance * (float) Math.sin(cameraPitch);
        float eyeZ = cameraDistance * (float) Math.cos(cameraPitch) * (float) Math.cos(cameraYaw);
        Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, 0, 0, 0, 0, 1, 0);

        GLES20.glUseProgram(program);
        vertexBuffer.position(0);
        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT,
                false, 12, vertexBuffer);
        float[] scene = parts;
        int count = scene.length / 9;
        for (int index = 0; index < count; index++) {
            int offset = index * 9;
            Matrix.setIdentityM(model, 0);
            Matrix.translateM(model, 0, scene[offset], scene[offset + 1], scene[offset + 2]);
            Matrix.scaleM(model, 0,
                    Math.max(0.05f, Math.min(scene[offset + 3], 100)),
                    Math.max(0.05f, Math.min(scene[offset + 4], 100)),
                    Math.max(0.05f, Math.min(scene[offset + 5], 100)));
            Matrix.multiplyMM(modelView, 0, view, 0, model, 0);
            Matrix.multiplyMM(mvp, 0, projection, 0, modelView, 0);
            GLES20.glUniformMatrix4fv(matrixLocation, 1, false, mvp, 0);
            GLES20.glUniform4f(colorLocation,
                    Math.max(0, Math.min(scene[offset + 6], 1)),
                    Math.max(0, Math.min(scene[offset + 7], 1)),
                    Math.max(0, Math.min(scene[offset + 8], 1)), 1.0f);
            indexBuffer.position(0);
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, INDICES.length,
                    GLES20.GL_UNSIGNED_SHORT, indexBuffer);
        }

        GLES20.glDisableVertexAttribArray(positionLocation);
    }

    private int createProgram(String vertexSource, String fragmentSource) {
        int vertex = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource);
        int fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource);
        int linked = GLES20.glCreateProgram();
        GLES20.glAttachShader(linked, vertex);
        GLES20.glAttachShader(linked, fragment);
        GLES20.glLinkProgram(linked);

        int[] status = new int[1];
        GLES20.glGetProgramiv(linked, GLES20.GL_LINK_STATUS, status, 0);
        if (status[0] == 0) {
            String message = GLES20.glGetProgramInfoLog(linked);
            GLES20.glDeleteProgram(linked);
            throw new IllegalStateException("Could not link 3D preview shader: " + message);
        }
        GLES20.glDeleteShader(vertex);
        GLES20.glDeleteShader(fragment);
        return linked;
    }

    private int compileShader(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        int[] status = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            String message = GLES20.glGetShaderInfoLog(shader);
            GLES20.glDeleteShader(shader);
            throw new IllegalStateException("Could not compile 3D preview shader: " + message);
        }
        return shader;
    }
}
