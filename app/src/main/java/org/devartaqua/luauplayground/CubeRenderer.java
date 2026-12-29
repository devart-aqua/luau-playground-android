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
    private final FloatBuffer sphereVertexBuffer;
    private final ShortBuffer sphereIndexBuffer;
    private final FloatBuffer wedgeVertexBuffer;
    private final ShortBuffer wedgeIndexBuffer;
    private final FloatBuffer gridBuffer;
    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] model = new float[16];
    private final float[] modelView = new float[16];
    private final float[] mvp = new float[16];
    private volatile float[] parts = new float[0];
    private volatile float yaw = 0.72f;
    private volatile float pitch = 0.58f;
    private volatile float distance = 12.0f;
    private volatile float targetX;
    private volatile float targetY;
    private volatile float targetZ;
    private volatile int selectedIndex = -1;
    private volatile int renderedFrameCount;
    private volatile int renderedPartCount;
    private volatile int lastGlError;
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

        float[][] sphere = makeSphere(12, 16);
        sphereVertexBuffer = floatBuffer(sphere[0]);
        sphereIndexBuffer = shortBuffer(makeGridIndices(12, 16));

        float[] wedgeVertices = {
                -0.5f,-0.5f,-0.5f,   0.5f,-0.5f,-0.5f,   0.5f,-0.5f,0.5f,  -0.5f,-0.5f,0.5f,
                -0.5f,-0.5f,-0.5f,   0.5f,-0.5f,-0.5f,  -0.5f,0.5f,-0.5f,
                -0.5f,-0.5f,0.5f,    0.5f,-0.5f,0.5f,   -0.5f,0.5f,-0.5f,
                0.5f,-0.5f,-0.5f,    0.5f,-0.5f,0.5f,   -0.5f,0.5f,-0.5f,
                -0.5f,-0.5f,-0.5f,  -0.5f,-0.5f,0.5f,   -0.5f,0.5f,-0.5f,
                0.5f,-0.5f,-0.5f,    0.5f,0.5f,-0.5f,    0.5f,-0.5f,0.5f
        };
        short[] wedgeIndices = {
                0,1,2, 0,2,3, 4,5,6, 7,8,9, 10,11,12, 13,14,15, 13,15,16
        };
        wedgeVertexBuffer = floatBuffer(wedgeVertices);
        wedgeIndexBuffer = shortBuffer(wedgeIndices);
        gridBuffer = makeGrid();
    }

    void setParts(float[] value) {
        parts = value.clone();
    }

    void setSelectedIndex(int index) {
        selectedIndex = index;
    }

    int getPartCount() {
        return parts.length / 13;
    }

    int getRenderedFrameCount() {
        return renderedFrameCount;
    }

    int getRenderedPartCount() {
        return renderedPartCount;
    }

    int getLastGlError() {
        return lastGlError;
    }

    float[] frameAll() {
        float[] scene = parts;
        int count = scene.length / 13;
        if (count == 0) {
            setCamera(0.72f, 0.58f, 12, 0, 0, 0);
            return new float[]{0, 0, 0, 12};
        }
        float minX = Float.POSITIVE_INFINITY, minY = minX, minZ = minX;
        float maxX = Float.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
        for (int i = 0; i < count; i++) {
            int offset = i * 13;
            float x = scene[offset], y = scene[offset + 1], z = scene[offset + 2];
            float hx = scene[offset + 3] * 0.5f;
            float hy = scene[offset + 4] * 0.5f;
            float hz = scene[offset + 5] * 0.5f;
            minX = Math.min(minX, x - hx); maxX = Math.max(maxX, x + hx);
            minY = Math.min(minY, y - hy); maxY = Math.max(maxY, y + hy);
            minZ = Math.min(minZ, z - hz); maxZ = Math.max(maxZ, z + hz);
        }
        float cx = (minX + maxX) * 0.5f;
        float cy = (minY + maxY) * 0.5f;
        float cz = (minZ + maxZ) * 0.5f;
        float extent = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
        float newDistance = Math.max(3, Math.min(50, extent * 1.8f + 3));
        setCamera(yaw, pitch, newDistance, cx, cy, cz);
        return new float[]{cx, cy, cz, newDistance};
    }

    void resetCamera() {
        setCamera(0.72f, 0.58f, 12, 0, 0, 0);
    }

    int pickPart(float screenX, float screenY, int width, int height) {
        float[] scene = parts;
        int count = scene.length / 13;
        if (count == 0 || width <= 0 || height <= 0) return -1;
        float tan = (float) Math.tan(Math.toRadians(45) * 0.5);
        float nx = (2 * screenX / width - 1) * (float) width / height * tan;
        float ny = (1 - 2 * screenY / height) * tan;

        float fx = targetX - distance * (float) Math.cos(pitch) * (float) Math.sin(yaw);
        float fy = targetY - distance * (float) Math.sin(pitch);
        float fz = targetZ - distance * (float) Math.cos(pitch) * (float) Math.cos(yaw);
        float forwardLength = length(fx, fy, fz);
        fx /= forwardLength; fy /= forwardLength; fz /= forwardLength;
        float rx = -fz, ry = 0, rz = fx;
        float rightLength = length(rx, ry, rz);
        rx /= rightLength; rz /= rightLength;
        float ux = ry * fz - rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy - ry * fx;
        float dx = fx + rx * nx + ux * ny;
        float dy = fy + ry * nx + uy * ny;
        float dz = fz + rz * nx + uz * ny;
        float directionLength = length(dx, dy, dz);
        dx /= directionLength; dy /= directionLength; dz /= directionLength;

        float ox = targetX - fx * distance;
        float oy = targetY - fy * distance;
        float oz = targetZ - fz * distance;
        float nearest = Float.POSITIVE_INFINITY;
        int selected = -1;
        for (int index = 0; index < count; index++) {
            int offset = index * 13;
            float hit = intersectBox(ox, oy, oz, dx, dy, dz,
                    scene[offset], scene[offset + 1], scene[offset + 2],
                    Math.max(0.05f, scene[offset + 3]) * 0.5f,
                    Math.max(0.05f, scene[offset + 4]) * 0.5f,
                    Math.max(0.05f, scene[offset + 5]) * 0.5f);
            if (hit >= 0 && hit < nearest) {
                nearest = hit;
                selected = index;
            }
        }
        return selected;
    }

    private static float length(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private static float intersectBox(float ox, float oy, float oz,
            float dx, float dy, float dz, float cx, float cy, float cz,
            float hx, float hy, float hz) {
        float tMin = 0;
        float tMax = Float.POSITIVE_INFINITY;
        float[] origins = {ox, oy, oz};
        float[] directions = {dx, dy, dz};
        float[] centers = {cx, cy, cz};
        float[] extents = {hx, hy, hz};
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(directions[axis]) < 0.0001f) {
                if (origins[axis] < centers[axis] - extents[axis]
                        || origins[axis] > centers[axis] + extents[axis]) return -1;
                continue;
            }
            float first = (centers[axis] - extents[axis] - origins[axis]) / directions[axis];
            float second = (centers[axis] + extents[axis] - origins[axis]) / directions[axis];
            if (first > second) {
                float swap = first; first = second; second = swap;
            }
            tMin = Math.max(tMin, first);
            tMax = Math.min(tMax, second);
            if (tMin > tMax) return -1;
        }
        return tMin;
    }

    void setCamera(float newYaw, float newPitch, float newDistance,
            float newTargetX, float newTargetY, float newTargetZ) {
        yaw = newYaw;
        pitch = Math.max(-1.2f, Math.min(newPitch, 1.2f));
        distance = Math.max(3.0f, Math.min(newDistance, 50.0f));
        targetX = newTargetX;
        targetY = newTargetY;
        targetZ = newTargetZ;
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
        float centerX = targetX;
        float centerY = targetY;
        float centerZ = targetZ;
        float eyeX = centerX + cameraDistance * (float) Math.cos(cameraPitch) * (float) Math.sin(cameraYaw);
        float eyeY = centerY + cameraDistance * (float) Math.sin(cameraPitch);
        float eyeZ = centerZ + cameraDistance * (float) Math.cos(cameraPitch) * (float) Math.cos(cameraYaw);
        Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ,
                centerX, centerY, centerZ, 0, 1, 0);

        GLES20.glUseProgram(program);
        vertexBuffer.position(0);
        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT,
                false, 12, vertexBuffer);
        drawGrid();
        float[] scene = parts;
        int count = scene.length / 13;
        for (int index = 0; index < count; index++) {
            int offset = index * 13;
            Matrix.setIdentityM(model, 0);
            Matrix.translateM(model, 0, scene[offset], scene[offset + 1], scene[offset + 2]);
            Matrix.rotateM(model, 0, (float) Math.toDegrees(scene[offset + 9]), 1, 0, 0);
            Matrix.rotateM(model, 0, (float) Math.toDegrees(scene[offset + 10]), 0, 1, 0);
            Matrix.rotateM(model, 0, (float) Math.toDegrees(scene[offset + 11]), 0, 0, 1);
            Matrix.scaleM(model, 0,
                    Math.max(0.05f, Math.min(scene[offset + 3], 100)),
                    Math.max(0.05f, Math.min(scene[offset + 4], 100)),
                    Math.max(0.05f, Math.min(scene[offset + 5], 100)));
            Matrix.multiplyMM(modelView, 0, view, 0, model, 0);
            Matrix.multiplyMM(mvp, 0, projection, 0, modelView, 0);
            GLES20.glUniformMatrix4fv(matrixLocation, 1, false, mvp, 0);
            if (index == selectedIndex) {
                GLES20.glUniform4f(colorLocation, 1.0f, 0.78f, 0.25f, 1.0f);
            } else {
                GLES20.glUniform4f(colorLocation,
                        Math.max(0, Math.min(scene[offset + 6], 1)),
                        Math.max(0, Math.min(scene[offset + 7], 1)),
                        Math.max(0, Math.min(scene[offset + 8], 1)), 1.0f);
            }
            boolean sphere = scene[offset + 12] == 1;
            boolean wedge = scene[offset + 12] == 2;
            FloatBuffer shapeVertices = sphere ? sphereVertexBuffer
                    : wedge ? wedgeVertexBuffer : vertexBuffer;
            ShortBuffer shapeIndices = sphere ? sphereIndexBuffer
                    : wedge ? wedgeIndexBuffer : indexBuffer;
            int shapeIndexCount = sphere ? sphereIndexBuffer.capacity()
                    : wedge ? wedgeIndexBuffer.capacity() : INDICES.length;
            shapeVertices.position(0);
            shapeIndices.position(0);
            GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT,
                    false, 12, shapeVertices);
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, shapeIndexCount,
                    GLES20.GL_UNSIGNED_SHORT, shapeIndices);
        }
        GLES20.glDisableVertexAttribArray(positionLocation);
        renderedPartCount = count;
        lastGlError = GLES20.glGetError();
        renderedFrameCount++;
    }

    private void drawGrid() {
            GLES20.glLineWidth(1.0f);
            gridBuffer.position(0);
            GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT,
                    false, 12, gridBuffer);
            GLES20.glUniformMatrix4fv(matrixLocation, 1, false,
                    multiplyProjectionView(), 0);
            int gridVertexCount = 84;
            GLES20.glUniform4f(colorLocation, 0.20f, 0.26f, 0.30f, 1);
            GLES20.glDrawArrays(GLES20.GL_LINES, 0, gridVertexCount);
            GLES20.glUniform4f(colorLocation, 0.88f, 0.28f, 0.28f, 1);
            GLES20.glDrawArrays(GLES20.GL_LINES, gridVertexCount, 2);
            GLES20.glUniform4f(colorLocation, 0.28f, 0.80f, 0.43f, 1);
            GLES20.glDrawArrays(GLES20.GL_LINES, gridVertexCount + 2, 2);
            GLES20.glUniform4f(colorLocation, 0.30f, 0.54f, 0.96f, 1);
            GLES20.glDrawArrays(GLES20.GL_LINES, gridVertexCount + 4, 2);
            vertexBuffer.position(0);
            GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT,
                    false, 12, vertexBuffer);
        }

        private float[] multiplyProjectionView() {
            float[] result = new float[16];
            Matrix.multiplyMM(result, 0, projection, 0, view, 0);
            return result;
        }

        private static FloatBuffer floatBuffer(float[] values) {
            FloatBuffer buffer = ByteBuffer.allocateDirect(values.length * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            buffer.put(values).position(0);
            return buffer;
        }

        private static ShortBuffer shortBuffer(short[] values) {
            ShortBuffer buffer = ByteBuffer.allocateDirect(values.length * 2)
                    .order(ByteOrder.nativeOrder()).asShortBuffer();
            buffer.put(values).position(0);
            return buffer;
        }

        private static float[][] makeSphere(int rings, int segments) {
            float[] vertices = new float[(rings + 1) * (segments + 1) * 3];
            for (int ring = 0; ring <= rings; ring++) {
                double latitude = Math.PI * ring / rings;
                for (int segment = 0; segment <= segments; segment++) {
                    double longitude = 2 * Math.PI * segment / segments;
                    int offset = (ring * (segments + 1) + segment) * 3;
                    vertices[offset] = (float) (0.5 * Math.sin(latitude) * Math.cos(longitude));
                    vertices[offset + 1] = (float) (0.5 * Math.cos(latitude));
                    vertices[offset + 2] = (float) (0.5 * Math.sin(latitude) * Math.sin(longitude));
                }
            }
            return new float[][]{vertices};
        }

        private static short[] makeGridIndices(int rings, int segments) {
            short[] indices = new short[rings * segments * 6];
            int cursor = 0;
            for (int ring = 0; ring < rings; ring++) {
                for (int segment = 0; segment < segments; segment++) {
                    int first = ring * (segments + 1) + segment;
                    int second = first + segments + 1;
                    indices[cursor++] = (short) first;
                    indices[cursor++] = (short) second;
                    indices[cursor++] = (short) (first + 1);
                    indices[cursor++] = (short) (first + 1);
                    indices[cursor++] = (short) second;
                    indices[cursor++] = (short) (second + 1);
                }
            }
            return indices;
        }

        private static FloatBuffer makeGrid() {
            float[] grid = new float[92 * 3];
            int cursor = 0;
            for (int coordinate = -10; coordinate <= 10; coordinate++) {
                grid[cursor++] = coordinate; grid[cursor++] = 0; grid[cursor++] = -10;
                grid[cursor++] = coordinate; grid[cursor++] = 0; grid[cursor++] = 10;
                grid[cursor++] = -10; grid[cursor++] = 0; grid[cursor++] = coordinate;
                grid[cursor++] = 10; grid[cursor++] = 0; grid[cursor++] = coordinate;
            }
            float[][] axes = {
                    {-10, 0, 0, 10, 0, 0}, {0, -10, 0, 0, 10, 0}, {0, 0, -10, 0, 0, 10}
            };
            for (float[] axis : axes) {
                for (float value : axis) {
                    grid[cursor++] = value;
                }
            }
            return floatBuffer(grid);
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
