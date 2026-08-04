package dev.engine_room.flywheel.backend.engine;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector4fc;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.mojang.blaze3d.pipeline.RenderTarget;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.instance.InstanceHandle;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.instance.InstanceWriter;
import dev.engine_room.flywheel.api.layout.Layout;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.model.Model.ConfiguredMesh;
import dev.engine_room.flywheel.backend.engine.embed.EnvironmentStorage;
import net.minecraft.resources.Identifier;

/**
 * {@link DrawManager} instancer 生命周期聚焦测试：按 key 去重、延迟初始化队列、
 * render() 的「有实例则初始化 / 空实例则丢弃」协议、clear 与 delete。
 * crumble 排序（doCrumblingSort）依赖 MC ModelBakery 静态数据，不在单测范围内。
 */
class TestDrawManager {
	private static final InstanceType<Instance> TYPE = new InstanceType<Instance>() {
		@Override
		public Instance create(InstanceHandle handle) {
			return null;
		}

		@Override
		public Layout layout() {
			return null;
		}

		@Override
		public InstanceWriter<Instance> writer() {
			return null;
		}

		@Override
		public Identifier vertexShader() {
			return null;
		}

		@Override
		public Identifier cullShader() {
			return null;
		}
	};

	@Test
	void sameKeyReturnsSameInstancer() {
		var dm = new FakeDrawManager();
		var model = modelWithValidMesh();
		var key = new InstancerKey<Instance>(null, TYPE, model, 0);

		var a = dm.getInstancer(key);
		var b = dm.getInstancer(key);

		Assertions.assertSame(a, b);
	}

	@Test
	void overloadMatchesKeyVersion() {
		var dm = new FakeDrawManager();
		var model = modelWithValidMesh();

		var viaArgs = dm.getInstancer(null, TYPE, model, 2);
		var viaKey = dm.getInstancer(new InstancerKey<Instance>(null, TYPE, model, 2));

		Assertions.assertSame(viaArgs, viaKey);
	}

	@Test
	void differentKeysReturnDifferentInstancers() {
		var dm = new FakeDrawManager();
		var model = modelWithValidMesh();

		var a = dm.getInstancer(new InstancerKey<Instance>(null, TYPE, model, 0));
		// bias 不同 → 不同 key
		var b = dm.getInstancer(new InstancerKey<Instance>(null, TYPE, model, 1));
		// model 实例不同（匿名实现按引用判等）→ 不同 key
		var c = dm.getInstancer(new InstancerKey<Instance>(null, TYPE, modelWithValidMesh(), 0));

		Assertions.assertNotSame(a, b);
		Assertions.assertNotSame(a, c);
		Assertions.assertEquals(3, dm.instancers().size());
	}

	@Test
	void renderInitializesQueuedInstancer() {
		var dm = new FakeDrawManager();
		var key = new InstancerKey<Instance>(null, TYPE, modelWithValidMesh(), 0);
		var instancer = (FakeInstancer) dm.getInstancer(key);
		instancer.instanceCount = 3;

		// 基类实现不使用这两个参数
		dm.upload(null, null);

		Assertions.assertEquals(List.of(key), dm.initialized);
		Assertions.assertTrue(dm.instancers().containsKey(key));

		// 队列已排空：第二帧不会重复初始化
		dm.upload(null, null);
		Assertions.assertEquals(1, dm.initialized.size());
	}

	@Test
	void renderDropsEmptyInstancer() {
		var dm = new FakeDrawManager();
		var key = new InstancerKey<Instance>(null, TYPE, modelWithValidMesh(), 0);
		var instancer = (FakeInstancer) dm.getInstancer(key);
		instancer.instanceCount = 0;

		dm.upload(null, null);

		Assertions.assertTrue(dm.initialized.isEmpty());
		Assertions.assertFalse(dm.instancers().containsKey(key));
	}

	@Test
	void emptyModelNotQueuedForInit() {
		var dm = new FakeDrawManager();
		var key = new InstancerKey<Instance>(null, TYPE, emptyModel(), 0);
		var instancer = (FakeInstancer) dm.getInstancer(key);
		instancer.instanceCount = 5;

		dm.upload(null, null);

		// model 无 meshes：instancer 被创建但不入初始化队列
		Assertions.assertTrue(dm.initialized.isEmpty());
		Assertions.assertTrue(dm.instancers().containsKey(key));
	}

	@Test
	void nullComponentMaterialNotQueuedForInit() {
		var dm = new FakeDrawManager();
		var key = new InstancerKey<Instance>(null, TYPE, modelWithNullMaterial(), 0);
		var instancer = (FakeInstancer) dm.getInstancer(key);
		instancer.instanceCount = 5;

		dm.upload(null, null);

		// material 含 null 组件：同上，不入初始化队列
		Assertions.assertTrue(dm.initialized.isEmpty());
		Assertions.assertTrue(dm.instancers().containsKey(key));
	}

	@Test
	void onRenderOriginChangedClearsAllInstancers() {
		var dm = new FakeDrawManager();
		var a = (FakeInstancer) dm.getInstancer(new InstancerKey<Instance>(null, TYPE, modelWithValidMesh(), 0));
		var b = (FakeInstancer) dm.getInstancer(new InstancerKey<Instance>(null, TYPE, modelWithValidMesh(), 1));

		dm.onRenderOriginChanged();

		Assertions.assertEquals(1, a.clearCalls);
		Assertions.assertEquals(1, b.clearCalls);
	}

	@Test
	void deleteClearsState() {
		var dm = new FakeDrawManager();
		var key = new InstancerKey<Instance>(null, TYPE, modelWithValidMesh(), 0);
		var instancer = (FakeInstancer) dm.getInstancer(key);
		instancer.instanceCount = 1;

		dm.delete();

		Assertions.assertTrue(dm.instancers().isEmpty());
		// 初始化队列也已清空：render 不会初始化任何 instancer
		dm.upload(null, null);
		Assertions.assertTrue(dm.initialized.isEmpty());
	}

	private static Model modelWithValidMesh() {
		return new Model() {
			@Override
			public List<ConfiguredMesh> meshes() {
				return List.of(new ConfiguredMesh(new StubMaterial(), null));
			}

			@Override
			public Vector4fc boundingSphere() {
				return null;
			}
		};
	}

	private static Model emptyModel() {
		return new Model() {
			@Override
			public List<ConfiguredMesh> meshes() {
				return List.of();
			}

			@Override
			public Vector4fc boundingSphere() {
				return null;
			}
		};
	}

	private static Model modelWithNullMaterial() {
		return new Model() {
			@Override
			public List<ConfiguredMesh> meshes() {
				return List.of(new ConfiguredMesh(null, null));
			}

			@Override
			public Vector4fc boundingSphere() {
				return null;
			}
		};
	}

	private static class FakeInstancer extends AbstractInstancer<Instance> {
		int instanceCount;
		int clearCalls;

		@SuppressWarnings("unchecked")
		FakeInstancer(InstancerKey<?> key) {
			super((InstancerKey<Instance>) key, null);
		}

		@Override
		public InstanceHandleImpl.State<Instance> revealInstance(InstanceHandleImpl<Instance> handle, Instance instance) {
			return null;
		}

		@Override
		public Instance createInstance() {
			return null;
		}

		@Override
		public void stealInstance(Instance instance) {
		}

		@Override
		public int instanceCount() {
			return instanceCount;
		}

		@Override
		public void parallelUpdate() {
		}

		@Override
		public void delete() {
		}

		@Override
		public void clear() {
			clearCalls++;
		}
	}

	private static class FakeDrawManager extends DrawManager<FakeInstancer> {
		final List<InstancerKey<?>> initialized = new ArrayList<>();

		@Override
		protected <I extends Instance> FakeInstancer create(InstancerKey<I> key) {
			return new FakeInstancer(key);
		}

		@Override
		protected <I extends Instance> void initialize(InstancerKey<I> key, FakeInstancer instancer) {
			initialized.add(key);
		}

		@Override
		public void renderCrumbling(List<Engine.CrumblingBlock> crumblingBlocks) {
		}

		@Override
		public void upload(LightStorage lightStorage, EnvironmentStorage environmentStorage) {
			flushInitializations();
		}

		@Override
		public void draw(RenderTarget target) {
		}

		@Override
		public void triggerFallback() {
		}

		@Override
		public MeshPool meshPool() {
			return null;
		}
	}
}
