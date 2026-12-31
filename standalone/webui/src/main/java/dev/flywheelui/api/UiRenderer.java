package dev.flywheelui.api;

/** Render-thread only. The host owns the current context, target framebuffer and swap. */
public interface UiRenderer extends AutoCloseable {
    void draw(UiFrame frame);
    @Override void close();
}
