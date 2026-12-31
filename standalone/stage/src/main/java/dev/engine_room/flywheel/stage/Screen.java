package dev.engine_room.flywheel.stage;

import static org.lwjgl.opengl.GL43C.GL_BGRA;
import static org.lwjgl.opengl.GL43C.GL_BLEND;
import static org.lwjgl.opengl.GL43C.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL43C.GL_COLOR;
import static org.lwjgl.opengl.GL43C.GL_COLOR_ATTACHMENT0;
import static org.lwjgl.opengl.GL43C.GL_COLOR_WRITEMASK;
import static org.lwjgl.opengl.GL43C.GL_DEPTH_TEST;
import static org.lwjgl.opengl.GL43C.GL_DRAW_FRAMEBUFFER;
import static org.lwjgl.opengl.GL43C.GL_DRAW_FRAMEBUFFER_BINDING;
import static org.lwjgl.opengl.GL43C.GL_FRAMEBUFFER_COMPLETE;
import static org.lwjgl.opengl.GL43C.GL_LINEAR;
import static org.lwjgl.opengl.GL43C.GL_ONE;
import static org.lwjgl.opengl.GL43C.GL_ONE_MINUS_SRC_ALPHA;
import static org.lwjgl.opengl.GL43C.GL_PIXEL_UNPACK_BUFFER;
import static org.lwjgl.opengl.GL43C.GL_PIXEL_UNPACK_BUFFER_BINDING;
import static org.lwjgl.opengl.GL43C.GL_RASTERIZER_DISCARD;
import static org.lwjgl.opengl.GL43C.GL_RGBA8;
import static org.lwjgl.opengl.GL43C.GL_RGBA;
import static org.lwjgl.opengl.GL43C.GL_SCISSOR_TEST;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE0;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_MAG_FILTER;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_MIN_FILTER;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_WRAP_S;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_WRAP_T;
import static org.lwjgl.opengl.GL43C.GL_TRIANGLES;
import static org.lwjgl.opengl.GL43C.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL43C.GL_VIEWPORT;
import static org.lwjgl.opengl.GL43C.glActiveTexture;
import static org.lwjgl.opengl.GL43C.glBindBuffer;
import static org.lwjgl.opengl.GL43C.glBindFramebuffer;
import static org.lwjgl.opengl.GL43C.glBindTexture;
import static org.lwjgl.opengl.GL43C.glBindVertexArray;
import static org.lwjgl.opengl.GL43C.glBlendFunc;
import static org.lwjgl.opengl.GL43C.glCheckFramebufferStatus;
import static org.lwjgl.opengl.GL43C.glClearBufferfv;
import static org.lwjgl.opengl.GL43C.glColorMaski;
import static org.lwjgl.opengl.GL43C.glDeleteFramebuffers;
import static org.lwjgl.opengl.GL43C.glDeleteProgram;
import static org.lwjgl.opengl.GL43C.glDeleteTextures;
import static org.lwjgl.opengl.GL43C.glDeleteVertexArrays;
import static org.lwjgl.opengl.GL43C.glDisable;
import static org.lwjgl.opengl.GL43C.glDisablei;
import static org.lwjgl.opengl.GL43C.glDrawArrays;
import static org.lwjgl.opengl.GL43C.glEnable;
import static org.lwjgl.opengl.GL43C.glEnablei;
import static org.lwjgl.opengl.GL43C.glFramebufferTexture2D;
import static org.lwjgl.opengl.GL43C.glGenFramebuffers;
import static org.lwjgl.opengl.GL43C.glGenTextures;
import static org.lwjgl.opengl.GL43C.glGenVertexArrays;
import static org.lwjgl.opengl.GL43C.glGetBooleani_v;
import static org.lwjgl.opengl.GL43C.glGetFloati_v;
import static org.lwjgl.opengl.GL43C.glGetInteger;
import static org.lwjgl.opengl.GL43C.glIsEnabled;
import static org.lwjgl.opengl.GL43C.glIsEnabledi;
import static org.lwjgl.opengl.GL43C.glTexImage2D;
import static org.lwjgl.opengl.GL43C.glTexParameteri;
import static org.lwjgl.opengl.GL43C.glTexSubImage2D;
import static org.lwjgl.opengl.GL43C.glUniform1f;
import static org.lwjgl.opengl.GL43C.glUniform1i;
import static org.lwjgl.opengl.GL43C.glUseProgram;
import static org.lwjgl.opengl.GL43C.glViewportIndexedf;

import java.nio.ByteBuffer;

import org.lwjgl.system.MemoryStack;

import dev.flywheelui.web.WebPage;

/** One background pass and a premultiplied overlay. Only the Stage thread touches GL. */
final class Screen implements AutoCloseable {
	private static final float[] TRANSPARENT = new float[4];
	private final int vao = glGenVertexArrays();
	private final int program;
	private final int texture = glGenTextures();
	private final float[] viewport = new float[4];
	private int target;
	private boolean bottomUp;
	private int width = Stage.W, height = Stage.H;

	static final String VERTEX = """
				#version 430 core
				out vec2 uv;
				void main(){
				    vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
				    uv=vec2(p.x,1-p.y);
				    gl_Position=vec4(p*2.-1.,0.,1.);
				}
				""";

	Screen() {
		program = StageProgram.link(VERTEX, """
				#version 430 core
				in vec2 uv;
				layout(binding=0) uniform sampler2D web;
				layout(location=0) uniform int overlay;
				layout(location=1) uniform float clockSeconds;
				layout(location=2) uniform bool bottomUp;
				out vec4 color;
				void main(){
				    if(overlay==1){color=texture(web,bottomUp ? vec2(uv.x,1.-uv.y) : uv);return;}
				    vec2 p=vec2(uv.x*1.778,1.-uv.y);
				    vec3 sky=mix(vec3(1,.97,.80),vec3(1,.76,.49),smoothstep(.3,1.,p.y));
				    float sun=length(p-vec2(1.34,.67));
				    sky=mix(sky,vec3(1,.99,.87),1.-smoothstep(.157,.16,sun));
				    for(int i=0;i<3;i++){
				        float n=float(i);
				        float ridge=.44-.048*n+.064*sin(p.x*5.+n)+.033*sin(p.x*12.+n*2.);
				        sky=mix(sky,mix(vec3(.93,.68,.45),vec3(.52,.57,.36),n*.5),1.-smoothstep(ridge,ridge+.004,p.y));
				    }
				    if(p.y<.31) sky=vec3(.84,.66,.33);
				    float rail=p.y-.309-.055*(p.x-.95)*(p.x-.95);
				    if(abs(rail)<.008 || abs(rail-.036)<.005 || (rail<.035 && rail>-.036 && fract(p.x*9.)<.084))
				        sky=vec3(1,.96,.81);
				    if(p.y<.242) sky=vec3(.74,.42,.27);
				    if(overlay==2){
				        vec2 q=(uv-vec2(.5,.88))*vec2(960.,540.);
				        if(abs(q.x)<135. && abs(q.y)<2.5) sky=vec3(.88,.62,.43);
				        if(abs(q.x-102.*sin(clockSeconds*2.4))<33. && abs(q.y)<2.5) sky=vec3(1.,.96,.77);
				    }
				    color=vec4(sky,1.);
				}
				""");
		glActiveTexture(GL_TEXTURE0);
		glBindTexture(GL_TEXTURE_2D, texture);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_BGRA, GL_UNSIGNED_BYTE, 0L);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
	}

	/** Loading and native recovery images use the logical canvas, top row first. */
	void upload(ByteBuffer pixels) {
		if (pixels.remaining() != Stage.W * Stage.H * 4)
			throw new IllegalArgumentException("Expected a complete native Stage overlay");
		glActiveTexture(GL_TEXTURE0);
		glBindTexture(GL_TEXTURE_2D, texture);
		if (width != Stage.W || height != Stage.H) {
			glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, Stage.W, Stage.H, 0, GL_BGRA, GL_UNSIGNED_BYTE, pixels);
			width = Stage.W;
			height = Stage.H;
		} else {
			glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, height, GL_BGRA, GL_UNSIGNED_BYTE, pixels);
		}
		bottomUp = false;
	}

	/** Render directly into the texture used by the final pass. No CPU copy or vertical blit. */
	void paint(WebPage page, int w, int h) {
		if (w <= 0 || h <= 0 || Math.round(Stage.H * (w / (float) Stage.W)) != h)
			throw new IllegalArgumentException("Expected a scaled 16:9 UI surface");
		int destination = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
		glGetFloati_v(GL_VIEWPORT, 0, viewport);
		try {
			if (w != width || h != height) resize(w, h);
			if (target == 0) {
				target = glGenFramebuffers();
				glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
				glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
			} else {
				glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
			}
			if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
				throw new IllegalStateException("Incomplete Stage UI framebuffer");
			glViewportIndexedf(0, 0, 0, width, height);
			clearOverlay();
			page.draw(Stage.W, Stage.H, width / (float) Stage.W);
			bottomUp = true;
		} finally {
			glBindFramebuffer(GL_DRAW_FRAMEBUFFER, destination);
			glViewportIndexedf(0, viewport[0], viewport[1], viewport[2], viewport[3]);
		}
	}

	private void resize(int w, int h) {
		int previous = glGetInteger(GL_TEXTURE_BINDING_2D);
		int unpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
		try {
			glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
			glBindTexture(GL_TEXTURE_2D, texture);
			glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
			width = w;
			height = h;
		} finally {
			glBindTexture(GL_TEXTURE_2D, previous);
			glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpack);
		}
	}

	private static void clearOverlay() {
		boolean scissor = glIsEnabledi(GL_SCISSOR_TEST, 0);
		boolean discard = glIsEnabled(GL_RASTERIZER_DISCARD);
		try (var stack = MemoryStack.stackPush()) {
			var mask = stack.malloc(4);
			glGetBooleani_v(GL_COLOR_WRITEMASK, 0, mask);
			if (scissor) glDisablei(GL_SCISSOR_TEST, 0);
			if (discard) glDisable(GL_RASTERIZER_DISCARD);
			glColorMaski(0, true, true, true, true);
			glClearBufferfv(GL_COLOR, 0, TRANSPARENT);
			glColorMaski(0, mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
			if (discard) glEnable(GL_RASTERIZER_DISCARD);
			if (scissor) glEnablei(GL_SCISSOR_TEST, 0);
		}
	}

	void loading(float time) {
		glUseProgram(program);
		glUniform1f(1, time);
		draw(2);
	}

	void draw(boolean overlay) { draw(overlay ? 1 : 0); }

	void drawUi(UiShader shader, int mode, float strength, float seconds) {
		if (shader == null || !shader.active() || mode == 0 || strength <= 0) {
			draw(true);
			return;
		}
		shader.bind(mode, strength, seconds, width, height, bottomUp);
		submit(true);
	}

	private void draw(int pass) {
		glUseProgram(program);
		glUniform1i(0, pass);
		if (pass == 1) glUniform1i(2, bottomUp ? 1 : 0);
		submit(pass == 1);
	}

	private void submit(boolean overlay) {
		glDisable(GL_DEPTH_TEST);
		if (overlay) {
			glEnable(GL_BLEND);
			glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
		}
		glActiveTexture(GL_TEXTURE0);
		glBindTexture(GL_TEXTURE_2D, texture);
		glBindVertexArray(vao);
		glDrawArrays(GL_TRIANGLES,0,3);
		glDisable(GL_BLEND);
	}

	@Override
	public void close() {
		if (target != 0) glDeleteFramebuffers(target);
		glDeleteTextures(texture);
		glDeleteVertexArrays(vao);
		glDeleteProgram(program);
	}
}
