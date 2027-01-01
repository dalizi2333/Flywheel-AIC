package dev.engine_room.flywheel.actorcheck;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;
import java.util.UUID;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import dev.engine_room.flywheel.api.skin.EntitySkinHost;
import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import io.github.tt432.dokimobs.Dokimobs;
import io.github.tt432.dokimobs.data.EntityDokiData;
import mods.flammpfeil.slashblade.SlashBlade;
import mods.flammpfeil.slashblade.entity.BladeItemEntity;
import mods.flammpfeil.slashblade.entity.BladeStandEntity;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import static dev.engine_room.flywheel.actorcheck.Control.*;

final class ServerScene {
	private static final boolean POSTGRES = "actor_probe".equals(System.getenv("FW_PG_USER"))
			&& "127.0.0.1".equals(System.getenv("FW_PG_HOST"));
	private static final boolean EXACT = Boolean.getBoolean("actor.exactReturn");
	private int tick, phase = -1, changed, y;
	private Sheep first, second;
	private final Sheep[] extra = new Sheep[Boolean.getBoolean("actor.sessionCrowd") ? 2 : 0];
	private EntityMaid maid;
	private BladeStandEntity stand;
	private Identifier sword;
	private String a, b;
	private ServerPlayer original;

	ServerScene() {
		NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, e -> {
			if (e.getEntity() instanceof Mob mob && !mob.hasCustomName()) e.setCanceled(true);
		});
	}

	private static void sql(Connection db, String text, Object... args) throws SQLException {
		try (var q = db.prepareStatement(text)) {
			for (int i = 0; i < args.length; i++) q.setObject(i + 1, args[i]);
			q.executeUpdate();
		}
	}

	private static Object subject(String id) {
		return POSTGRES ? UUID.fromString(id) : id;
	}

	// Test-only writer on the isolated server. Give B real bindings but deliberately no entitlement.
	private void bind(Connection db, Identifier adapter, Identifier target, String file) throws Exception {
		var skin = SkinAsset.decode(Files.readAllBytes(Path.of("test-input", file + ".fwskin")));
		sql(db, "INSERT INTO fw_asset VALUES ('default',?,?) ON CONFLICT DO NOTHING", skin.digest(), skin.encoded());
		sql(db, "INSERT INTO fw_entitlement VALUES ('default',?,?) ON CONFLICT DO NOTHING", subject(a), skin.digest());
		for (var viewer : new String[]{a, b}) {
			sql(db, "INSERT INTO fw_binding VALUES ('default',?,?,?,1,?) ON CONFLICT (realm,subject,adapter,target) "
					+ "DO UPDATE SET revision=fw_binding.revision+1,digest=excluded.digest",
					subject(viewer), adapter.toString(), target.toString(), skin.digest());
		}
	}

	private void authorize(boolean allow) throws Exception {
		authorize(allow, false);
	}

	private void authorize(boolean allow, boolean mismatch) throws Exception {
		try (var db = POSTGRES ? SkinDatabase.connect() : LocalAssetDatabase.open(LocalAssetDatabase.file(Path.of(".")))) {
			db.setAutoCommit(false);
			if (allow) {
				bind(db, Dokimobs.SKIN, EntitySkinHost.key(first.getUUID()), mismatch ? "jade" : "bell");
				bind(db, Dokimobs.SKIN, EntitySkinHost.key(second.getUUID()), mismatch ? "jade" : "bell");
				for (var sheep : extra) bind(db, Dokimobs.SKIN, EntitySkinHost.key(sheep.getUUID()), mismatch ? "jade" : "bell");
				bind(db, TouhouLittleMaid.SKIN, EntitySkinHost.key(maid.getUUID()), mismatch ? "jade" : "courier");
				bind(db, SlashBlade.SKIN, sword, mismatch ? "bell" : "jade");
			} else {
				// Exercise grant revocation even when the mapping was left untouched.
				sql(db, "DELETE FROM fw_entitlement WHERE realm='default' AND subject=?", subject(a));
			}
			db.commit();
		}
	}

	private <T extends Mob> T place(ServerLevel level, T mob, int x, String name) {
		mob.setNoAi(true);
		mob.setCustomName(Component.literal(name));
		mob.setPersistenceRequired();
		mob.setInvulnerable(true);
		mob.snapTo(x + .5, y, 4.8, 180, 0);
		mob.setYBodyRot(180);
		mob.setYHeadRot(180);
		check(level.addFreshEntity(mob), "Spawn " + name);
		return mob;
	}

	private void home(ServerPlayer owner) {
		check(owner.teleportTo(owner.level(), -.25, y, .5, Set.of(), -9, 12, true), "Teleport A");
	}

	private void init(ServerLevel level, ServerPlayer owner, ServerPlayer viewer) throws CommandSyntaxException {
		original = owner;
		a = owner.getUUID().toString();
		b = viewer.getUUID().toString();
		y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
		home(owner);
		check(viewer.teleportTo(level, 1.35, y, .5, Set.of(), 10, 12, true), "Teleport B");
		first = place(level, EntityType.SHEEP.create(level, EntitySpawnReason.COMMAND), -2, "BellA");
		second = place(level, EntityType.SHEEP.create(level, EntitySpawnReason.COMMAND), 2, "BellB");
		EntityDokiData.setDoki(first, true);
		EntityDokiData.setDoki(second, true);
		for (int i = 0; i < extra.length; i++) {
			int x = i == 0 ? -3 : 3;
			extra[i] = place(level, EntityType.SHEEP.create(level, EntitySpawnReason.COMMAND), x, "Extra" + i);
			extra[i].snapTo(x + .5, y, 7.5, 180, 0);
			EntityDokiData.setDoki(extra[i], true);
		}
		if (extra.length == 0 && Boolean.getBoolean("actor.sessionSolve")) {
			// A public, unbound rig guarantees a mixed palette even once both grants have settled.
			var free = place(level, EntityType.SHEEP.create(level, EntitySpawnReason.COMMAND), 4, "Public");
			free.snapTo(4.5, y, 6.4, 180, 0);
			EntityDokiData.setDoki(free, true);
		}
		maid = new EntityMaid(level);
		maid.tame(owner);
		maid.setModelId("touhou_little_maid:hakurei_reimu");
		if (Boolean.getBoolean("actor.ysmMaid")) {
			maid.setYsmModel("@example", "0", Component.literal("@example"));
			maid.setIsYsmModel(true);
		}
		place(level, maid, 0, "Courier");
		var definition = SlashBlade.getSlashBladeDefinitionRegistry(level).getValue(SlashBlade.prefix("yasha"));
		var blade = definition.getBlade(level.registryAccess());
		blade.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		var other = blade.copy();
		owner.setItemInHand(InteractionHand.MAIN_HAND, blade);
		owner.getInventory().setItem(1, other);
		var server = level.getServer();
		var source = server.createCommandSourceStack().withSuppressedOutput();
		// Top-lit fixed scene. The two reference captures straddle a revoke and a new grant.
		// Keep the sun at the same angle regardless of shader compile time on either client.
		for (String command : new String[]{"weather clear", "time set 6000", "gamerule minecraft:advance_time false"}) {
			server.getCommands().performPrefixedCommand(source, command);
		}
		if (Boolean.getBoolean("actor.checkWorld")) {
			// The marker is jade. Keep sunlit grass out of the stand's projected region.
			int floor = y - 1;
			server.getCommands().performPrefixedCommand(source, "fill -12 " + floor + " -2 12 " + floor + " 16 minecraft:smooth_stone");
		}
		var dispatcher = server.getCommands().getDispatcher();
		check(!dispatcher.getRoot().getChild("aic_target").canUse(source.withPermission(PermissionSet.NO_PERMISSIONS)),
				"Non-admin argument tree exposes the target command");
		check(dispatcher.execute("aic_target entity " + first.getUUID(), source) > 0, "Missing sheep route");
		check(dispatcher.execute("aic_target entity " + maid.getUUID(), source) > 0, "Missing maid route");
		check(dispatcher.execute("aic_target held ViewerA", source) == 0 && id(blade) == null, "Read mutated the sword");
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "aic_target mark ViewerA");
		sword = id(owner.getMainHandItem());
		check(sword != null && id(other) == null, "Instance leaked to identical blade");
		check(dispatcher.execute("aic_target mark ViewerA", source) == 1
				&& dispatcher.execute("aic_target held ViewerA", source) == 1
				&& sword.equals(id(owner.getMainHandItem())), "Marking a second time changed the target");
		LOG.info("ACTOR_COMMAND_PASS entity=2 item=1 duplicate=0");
	}

	private static Identifier id(ItemStack stack) {
		var content = ItemSkinInstance.content(SlashBlade.SKIN, stack);
		return content == null ? null : ItemSkinInstance.target(stack, SlashBlade.SKIN, content);
	}

	void tick(ServerPlayer owner) throws Exception {
		if (++tick < 30) return;
		var level = owner.level();
		var viewer = level.getServer().getPlayerList().getPlayerByName("ViewerB");
		check(viewer != null, "Lost B");
		if (!EXACT && phase == 7 && tick - changed == 40) home(owner);
		if (phase == 10 && owner == original) return;
		if (phase >= 0 && (tick - changed < (!EXACT && (phase == 6 || phase == 7) ? 60 : 24) || !has("ok." + phase + ".ViewerA") || !has("ok." + phase + ".ViewerB"))) return;
		switch (++phase) {
		case 0 -> init(level, owner, viewer);
		case 1 -> authorize(true);
		case 2 -> {
			var item = new ItemEntity(level, .5, y + .3, 2.8, owner.getMainHandItem().copy());
			item.setDeltaMovement(Vec3.ZERO);
			item.setNeverPickUp();
			owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			check(level.addFreshEntity(item), "Drop");
		}
		case 3 -> {
			var drops = level.getEntitiesOfClass(BladeItemEntity.class, owner.getBoundingBox().inflate(8));
			check(drops.size() == 1 && sword.equals(id(drops.getFirst().getItem())), "Lost drop");
			var item = drops.getFirst();
			viewer.teleportTo(level, .9, y, 2.8, Set.of(), 168, 5, true);
			item.setNoPickUpDelay();
			item.playerTouch(viewer);
			check(item.isRemoved(), "Blade pickup rejected");
			// Other mods can give a guide book on login. Equip the slot the real pickup selected.
			var inventory = viewer.getInventory();
			for (int slot = 0; slot < inventory.getContainerSize(); ++slot) {
				if (!sword.equals(id(inventory.getItem(slot)))) continue;
				var previous = viewer.getMainHandItem();
				viewer.setItemInHand(InteractionHand.MAIN_HAND, inventory.getItem(slot));
				if (slot != inventory.getSelectedSlot()) inventory.setItem(slot, previous);
				break;
			}
			check(sword.equals(id(viewer.getMainHandItem())), "B lost the instance after pickup");
		}
		case 4 -> {
			stand = BladeStandEntity.createInstanceFromPos(level, new BlockPos(0, y, 3), Direction.UP, SlashBladeItems.BLADESTAND_1.get());
			stand.setItem(viewer.getMainHandItem().copy(), false);
			viewer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			viewer.teleportTo(level, 1.35, y, .5, Set.of(), 10, 12, true);
			check(level.addFreshEntity(stand) && sword.equals(id(stand.getItem())), "Stand");
		}
		case 5 -> EntityDokiData.setDoki(first, false);
		case 6 -> {
			EntityDokiData.setDoki(first, true);
			check(owner.teleportTo(level, 320, y, .5, Set.of(), 0, 0, true), "Tracking exit");
		}
		case 7 -> {
			if (EXACT) home(owner);
			else check(owner.teleportTo(level, -1, y, -.75, Set.of(), -15, 10, true), "Tracking return");
			LOG.info("ACTOR_RETURN exact={}", EXACT);
		}
		case 8 -> {} // Reload the authorized client while the server remains in the same scene.
		case 9 -> authorize(false);
		case 10 -> authorize(true);
		case 11 -> {
			check(a.equals(owner.getUUID().toString()) && original.isRemoved(), "Expected same viewer on a new connection");
			home(owner);
		}
		case 12 -> {
			// Foil was checked while moving the same marked weapon onto the stand. Its
			// animated hue must not mask the blade colour in the wrong/correct rig pair.
			var display = stand.getItem().copy();
			display.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
			stand.setItem(display, false);
			check(!stand.getItem().hasFoil() && sword.equals(id(stand.getItem())), "Display lost marked weapon");
			authorize(true, true);
		}
		case 13 -> authorize(true);
		default -> throw new AssertionError("Unexpected stage");
		}
		changed = tick;
		LOG.info("ACTOR_SERVER_STAGE {}", phase);
		signal("stage." + phase);
	}

	void verify() {
		check(phase == 13 && stand.isAlive() && first.isAlive() && maid.isAlive(), "Incomplete protected actor scenario");
	}
}
