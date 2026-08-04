package dev.engine_room.flywheel.backend.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.datafixers.util.Pair;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.task.Plan;
import dev.engine_room.flywheel.backend.FlwBackend;
import dev.engine_room.flywheel.backend.engine.embed.Environment;
import dev.engine_room.flywheel.backend.engine.embed.EnvironmentStorage;
import dev.engine_room.flywheel.lib.task.ForEachPlan;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.ModelBakery;

public abstract class DrawManager<N extends AbstractInstancer<?>> {
	private static final boolean MODEL_WARNINGS = Boolean.getBoolean("flywheel.modelWarnings");

	/**
	 * A map of instancer keys to instancers.
	 *
	 * <p>This map is populated as instancers are requested and contains both initialized and uninitialized instancers.
	 */
	protected final Map<InstancerKey<?>, N> instancers = new ConcurrentHashMap<>();
	/**
	 * A list of instancers that have not yet been initialized.
	 *
	 * <p>All new instancers land here before having resources allocated in {@link #render}.
	 */
	protected final Queue<UninitializedInstancer<N, ?>> initializationQueue = new ConcurrentLinkedQueue<>();

	/**
	 * Function object to pass into computeIfAbsent.
	 * <p>Create once and cache to avoid allocating every time.
	 */
	protected final Function<InstancerKey<?>, N> createAndDeferInit = this::createAndDeferInit;

	public <I extends Instance> AbstractInstancer<I> getInstancer(Environment environment, InstanceType<I> type, Model model, int bias) {
		return getInstancer(new InstancerKey<>(environment, type, model, bias));
	}

	@SuppressWarnings("unchecked")
	public <I extends Instance> AbstractInstancer<I> getInstancer(InstancerKey<I> key) {
		return (AbstractInstancer<I>) instancers.computeIfAbsent(key, createAndDeferInit);
	}

	public Plan<RenderContext> createFramePlan() {
		// Go wide on instancers to process deletions in parallel.
		return ForEachPlan.of(() -> new ArrayList<>(instancers.values()), AbstractInstancer::parallelUpdate);
	}

	/**
	 * 26.1.2 C12-eq-revert: 恢复基线渲染入口。
	 * 初始化待建 instancer 的资源分配（原 {@code render} 第一段）。
	 * <p>Thread safety: flush is called from the render thread after all visual updates have been made,
	 * so there are no:tm: threads we could be racing with.
	 */
	public void render(LightStorage lightStorage, EnvironmentStorage environmentStorage) {
	        flushInitializations();
	}
	
	/**
	 * C12: 初始化待建 instancer 的资源分配（原 {@code render} 第一段，抽取为受保护方法）。
	 * <p>Thread safety: flush is called from the render thread after all visual updates have been made,
	 * so there are no:tm: threads we could be racing with.
	 */
	protected void flushInitializations() {
		for (var init : initializationQueue) {
			var instancer = init.instancer();
			if (instancer.instanceCount() > 0) {
				initialize(init.key(), instancer);
			} else {
				instancers.remove(init.key());
			}
		}
		initializationQueue.clear();
	}

	/**
	 * C12: 上传本帧实例/光照/材质数据到 GPU（必须在 FrameGraph pass 创建之前执行，
	 * CommandEncoder 在 RenderPass 内拒绝 writeToBuffer/mapBuffer）。
	 *
	 * @param lightStorage       光照存储
	 * @param environmentStorage 环境存储
	 */
	public abstract void upload(LightStorage lightStorage, EnvironmentStorage environmentStorage);

	/**
	 * C12: 在 FrameGraph pass 的 executes 内绘制到指定 {@link RenderTarget}。
	 *
	 * @param target 由 FrameGraph {@code targetBundle.main} 提供的渲染目标
	 */
	public abstract void draw(RenderTarget target);
	
	/**
	 * 26.1.2 C12-eq-revert: 选择 Flywheel 实例化渲染的绘制目标（恢复基线语义）。
	 * 开启 shader transparency（改进的透明度）时绘制到 item entity 合成目标，否则主渲染目标。
	 */
	public static RenderTarget renderTargetForFrame() {
	        if (Minecraft.useShaderTransparency()) {
	                RenderTarget target = Minecraft.getInstance()
	                                .levelRenderer.getItemEntityTarget();
	                if (target != null) {
	                        return target;
	                }
	        }
	        return Minecraft.getInstance()
	                        .getMainRenderTarget();
	}

	public void onRenderOriginChanged() {
		instancers.values()
				.forEach(AbstractInstancer::clear);
	}

	public abstract void renderCrumbling(List<Engine.CrumblingBlock> crumblingBlocks);

	protected abstract <I extends Instance> N create(InstancerKey<I> type);

	protected abstract <I extends Instance> void initialize(InstancerKey<I> key, N instancer);

	private N createAndDeferInit(InstancerKey<?> key) {
		var out = create(key);

		// Only queue the instancer for initialization if it has anything to render.
		if (modelHasNoIssues(key.model())) {
			// Thread safety: this method is called atomically from within computeIfAbsent,
			// so you'd think we don't need extra synchronization to protect the queue, but
			// somehow threads can race here and wind up never initializing an instancer.
			initializationQueue.add(new UninitializedInstancer<>(key, out));
		}
		return out;
	}

	private static boolean modelHasNoIssues(Model model) {
		// No point in setting up resources for something that will never be rendered.
		if (model.meshes().isEmpty()) {
			if (MODEL_WARNINGS) {
				StringBuilder builder = new StringBuilder();
				builder.append("Creating an instancer for a model with no meshes! Stack trace:");

				StackWalker.getInstance()
						.forEach(f -> builder.append("\n\t")
								.append(f.toString()));

				FlwBackend.LOGGER.warn(builder.toString());
			}
			return false;
		}

		// Catch nullability issues here so the backend doesn't explode later.
		List<Model.ConfiguredMesh> meshes = model.meshes();
		for (int i = 0; i < meshes.size(); i++) {
			var mesh = meshes.get(i);
			if (!MaterialRenderState.materialIsAllNonNull(mesh.material())) {
				if (MODEL_WARNINGS) {
					StringBuilder builder = new StringBuilder();
					builder.append("ConfiguredMesh at index ")
							.append(i)
							.append(" has null components in its material! Stack trace:");

					StackWalker.getInstance()
							.forEach(f -> builder.append("\n\t")
									.append(f.toString()));

					FlwBackend.LOGGER.warn(builder.toString());
				}
				return false;
			}
		}

		return true;
	}

	@FunctionalInterface
	protected interface State2Instancer<I extends AbstractInstancer<?>> {
		// I tried using a plain Function<State<?>, I> here, but it exploded with type errors.
		@Nullable I apply(InstanceHandleImpl.State<?> state);
	}

	protected static <I extends AbstractInstancer<?>> Map<GroupKey<?>, Int2ObjectMap<List<Pair<I, InstanceHandleImpl<?>>>>> doCrumblingSort(List<Engine.CrumblingBlock> crumblingBlocks, State2Instancer<I> cast) {
		Map<GroupKey<?>, Int2ObjectMap<List<Pair<I, InstanceHandleImpl<?>>>>> byType = new HashMap<>();
		for (Engine.CrumblingBlock block : crumblingBlocks) {
			int progress = block.progress();

			if (progress < 0 || progress >= ModelBakery.DESTROY_TYPES.size()) {
				continue;
			}

			for (Instance instance : block.instances()) {
				// Filter out instances that weren't created by this engine.
				// If all is well, we probably shouldn't take the `continue`
				// branches but better to do checked casts.
				if (!(instance.handle() instanceof InstanceHandleImpl<?> impl)) {
					continue;
				}

				var instancer = cast.apply(impl.state);

				if (instancer == null) {
					continue;
				}

				byType.computeIfAbsent(new GroupKey<>(instancer.type, instancer.environment), $ -> new Int2ObjectArrayMap<>())
						.computeIfAbsent(progress, $ -> new ArrayList<>())
						.add(Pair.of(instancer, impl));
			}
		}
		return byType;
	}

	public void delete() {
		instancers.clear();
		initializationQueue.clear();
	}

	public abstract void triggerFallback();

	public abstract MeshPool meshPool();

	public Map<InstancerKey<?>, N> instancers() {
		return instancers;
	}

	protected record UninitializedInstancer<N, I extends Instance>(InstancerKey<I> key, N instancer) {
	}
}
