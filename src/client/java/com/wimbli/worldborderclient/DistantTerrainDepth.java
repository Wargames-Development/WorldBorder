package com.wimbli.worldborderclient;

import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import cpw.mods.fml.common.FMLLog;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/** Owns a same-frame copy of DH's opaque depth, before water can overwrite it. */
public final class DistantTerrainDepth
{
    private static final IntBuffer VIEWPORT = BufferUtils.createIntBuffer(16);
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
    private static final int[] viewport = new int[4];
    private static int texture, width, height, program;
    private static boolean ready, failed;
    private static boolean reverse, zeroToOne;
    private static float biasZ, biasW;
    private static int oldProgram, oldActive, oldDepthBinding;

    private DistantTerrainDepth() {}

    public static void beginFrame() { ready = false; }

    public static boolean isNeeded()
    {
        ClientBorderState.Snapshot state = ClientBorderState.get();
        Minecraft mc = Minecraft.getMinecraft();
        if (!state.enabled || mc.theWorld == null || failed) return false;
        Entity camera = mc.renderViewEntity != null ? mc.renderViewEntity : mc.thePlayer;
        if (camera == null) return false;
        double range = ClientBorderVisibility.captureRange();
        return Math.abs(camera.posX - state.minX) <= range || Math.abs(camera.posX - state.maxX) <= range
            || Math.abs(camera.posZ - state.minZ) <= range || Math.abs(camera.posZ - state.maxZ) <= range;
    }

    /** Matrix is row-major, as returned by DH's public API. Called on the render thread. */
    public static void capture(float[] matrix, float clipBiasZ, float clipBiasW,
                               boolean reverseZ, boolean zeroToPositiveOne)
    {
        if (!isNeeded()) return;
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        int binding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int readFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        try
        {
            VIEWPORT.clear();
            GL11.glGetInteger(GL11.GL_VIEWPORT, VIEWPORT);
            for (int i = 0; i < 4; i++) viewport[i] = VIEWPORT.get(i);
            if (viewport[2] <= 0 || viewport[3] <= 0) return;
            if (texture == 0) texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
            if (width != viewport[2] || height != viewport[3])
            {
                width = viewport[2]; height = viewport[3];
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F, width, height,
                    0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (java.nio.ByteBuffer)null);
            }
            // DH may bind only the draw target. Copy from that target, then restore read state.
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,
                GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING));
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0,
                viewport[0], viewport[1], width, height);
            MATRIX.clear(); MATRIX.put(matrix).flip();
            reverse = reverseZ; zeroToOne = zeroToPositiveOne;
            biasZ = clipBiasZ; biasW = clipBiasW;
            ready = true;
        }
        finally
        {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, binding);
            GL13.glActiveTexture(active);
        }
    }

    public static boolean begin()
    {
        if (failed || !GLContext.getCapabilities().OpenGL20) return false;
        if (program == 0)
        {
            try { program = createProgram(); }
            catch (Exception ex)
            {
                failed = true;
                FMLLog.warning("WorldBorder: border depth shader unavailable: %s", ex.toString());
                return false;
            }
        }
        oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        oldActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        oldDepthBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL20.glUseProgram(program);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "borderTexture"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "useDhDepth"), ready ? 1 : 0);
        GL20.glUniform2f(GL20.glGetUniformLocation(program, "dhDepthBias"), biasZ, biasW);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "opaqueDepth"), 2);
        GL20.glUniform4f(GL20.glGetUniformLocation(program, "depthViewport"),
            viewport[0], viewport[1], viewport[2], viewport[3]);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "reverseDepth"), reverse ? 1 : 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "zeroToOne"), zeroToOne ? 1 : 0);
        if (ready) GL20.glUniformMatrix4(GL20.glGetUniformLocation(program, "dhMvp"), true, MATRIX);
        return true;
    }

    public static void end()
    {
        GL20.glUseProgram(oldProgram);
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldDepthBinding);
        GL13.glActiveTexture(oldActive);
    }

    private static int createProgram() throws Exception
    {
        int vertex = 0, fragment = 0, result = GL20.glCreateProgram();
        boolean linked = false;
        try
        {
            vertex = compile(GL20.GL_VERTEX_SHADER, "border.vert");
            fragment = compile(GL20.GL_FRAGMENT_SHADER, "border.frag");
            GL20.glAttachShader(result, vertex); GL20.glAttachShader(result, fragment);
            GL20.glLinkProgram(result);
            if (GL20.glGetProgrami(result, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetProgramInfoLog(result, 4096));
            linked = true;
            return result;
        }
        finally
        {
            if (vertex != 0) GL20.glDeleteShader(vertex);
            if (fragment != 0) GL20.glDeleteShader(fragment);
            if (!linked) GL20.glDeleteProgram(result);
        }
    }

    private static int compile(int type, String name) throws Exception
    {
        ResourceLocation resource = new ResourceLocation(WorldBorderClientMod.MODID, "shaders/" + name);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream input = Minecraft.getMinecraft().getResourceManager().getResource(resource).getInputStream())
        {
            byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
        }
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, new String(bytes.toByteArray(), "UTF-8"));
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0)
        {
            String log = GL20.glGetShaderInfoLog(shader, 4096);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException(log);
        }
        return shader;
    }
}
