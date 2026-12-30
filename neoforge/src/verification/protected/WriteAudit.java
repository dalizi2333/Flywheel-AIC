// JDK 25 source launcher, run after the clients have closed. JFR records paths and stacks, never payloads.
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import jdk.jfr.consumer.RecordingFile;

class WriteAudit {
	private static int rejoinB(Path run) {
		if (Files.isRegularFile(run.resolve("split-views"))) return 7;
		return Files.isRegularFile(run.resolve("shared-avatars")) ? 11 : 0;
	}

	public static void main(String[] args) throws Exception {
		if (args.length < 2 || args.length > 4) throw new IllegalArgumentException("Expected all clients plus any rejoins");
		Path run = Path.of(args[0]).toAbsolutePath().getParent().getParent();
		boolean tracking = Files.isRegularFile(run.resolve("tracking"));
		boolean instances = Files.isRegularFile(run.resolve("protected-actors")) || Files.isRegularFile(run.resolve("instance")) || Files.isRegularFile(run.resolve("burst"))
				|| Files.isRegularFile(run.resolve("avatar"));
		var pending = new HashSet<>(Set.of("ViewerA.jfr", "ViewerB.jfr"));
		int rejoin = rejoinB(run);
		if (Files.isRegularFile(run.resolve("hot-swap"))) pending.add("ViewerC.jfr");
		if (rejoin != 0) pending.addAll(Set.of("ViewerC.jfr", "Rejoin" + rejoin + ".jfr"));
		if (tracking) pending.add("Rejoin12.jfr");
		if (Files.isRegularFile(run.resolve("mixed-avatar"))) pending.add("Rejoin4.jfr");
		if (Files.isRegularFile(run.resolve("reuse"))) pending.add("Rejoin8.jfr");
		if (!instances) pending.addAll(Set.of("Rejoin3.jfr", "Rejoin5.jfr"));
		for (String arg : args) {
			var file = Path.of(arg).toAbsolutePath();
			if (!run.equals(file.getParent().getParent()) || !pending.remove(file.getFileName().toString()))
				throw new AssertionError("Unexpected or duplicate recording " + file);
			inspect(file, instances);
		}
		if (!pending.isEmpty()) throw new AssertionError("Missing recordings " + pending);
	}

	static Set<String> instanceReceipts(Path file) {
		String role = file.getFileName().toString().replace(".jfr", "");
		Path run = file.getParent().getParent();
		int rejoin = rejoinB(run);
		boolean hotSwap = Files.isRegularFile(run.resolve("hot-swap"));
		boolean tracking = Files.isRegularFile(run.resolve("tracking"));
		if (tracking && role.equals("Rejoin12")) return Set.of("ViewerA.receipt12");
		boolean mixed = Files.isRegularFile(run.resolve("mixed-avatar"));
		if (mixed && role.equals("Rejoin4")) return Set.of("ViewerA.receipt4");
		boolean reuse = Files.isRegularFile(run.resolve("reuse"));
		if (reuse && role.equals("Rejoin8")) return Set.of("ViewerA.receipt8");
		int first = 0;
		if (rejoin != 0 && role.equals("Rejoin" + rejoin)) {
			role = "ViewerB";
			first = rejoin;
		}
		if (!role.equals("ViewerA") && !role.equals("ViewerB") && !((rejoin != 0 || hotSwap) && role.equals("ViewerC")))
			throw new AssertionError("Unknown client");
		var expected = new HashSet<String>();
		int last = Files.isRegularFile(run.resolve("observers")) ? 9 : 5;
		if (Files.isRegularFile(run.resolve("avatar"))) last = hotSwap ? 13 : 3;
		if (mixed && role.equals("ViewerB")) last = 4;
		if (rejoin != 0) last = role.equals("ViewerB") && first == 0 ? rejoin - 2 : rejoin + 2;
		if (tracking) last = role.equals("ViewerA") ? 11 : 12;
		if (reuse) last = role.equals("ViewerA") ? 7 : 8;
		if (Files.isRegularFile(run.resolve("cluster")) || Files.isRegularFile(run.resolve("combined"))) last = 7;
		if (Files.isRegularFile(run.resolve("protected-actors"))) last = 13;
		for (int phase = first; phase <= last; phase++) expected.add(role + ".receipt" + phase);
		return expected;
	}

	static void inspect(Path file, boolean instances) throws Exception {
		int writes = 0, resizeMessages = 0;
		var paths = new HashSet<String>();
		var receipts = new HashSet<String>();
		try (var recording = new RecordingFile(file)) {
			while (recording.hasMoreEvents()) {
				var event = recording.readEvent();
				String name = event.getEventType().getName();
				if (name.equals("jdk.DataLoss")) throw new AssertionError("JFR data lost");
				if (!name.equals("jdk.FileWrite") || event.getLong("bytesWritten") == 0) continue;
				writes++;
				var path = event.getString("path");
				paths.add(path);
				if (path != null && path.matches(".*Viewer[ABC]\\.receipt[0-9]+")) receipts.add(Path.of(path).getFileName().toString());
				var trace = event.getStackTrace();
				if (trace == null) throw new AssertionError("Missing FileWrite stack");
				for (var frame : trace.getFrames()) {
					var type = frame.getMethod().getType().getName();
					if (type.startsWith("dev.engine_room.flywheel.backend.actor.SessionParts") ||
							type.startsWith("dev.engine_room.flywheel.backend.actor.SkinnedEntityPass") ||
							type.startsWith("io.github.tt432.dokimobs.DokiSink") ||
							type.startsWith("io.github.tt432.dokimobs.DokiSkinPose") ||
							type.startsWith("mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState") ||
							type.startsWith("com.github.tartaricacid.touhoulittlemaid.client.renderer.BedrockPose$SkinPose") ||
							type.startsWith("mods.flammpfeil.slashblade.client.renderer.util.BladeGeometry") ||
							type.startsWith("com.github.tartaricacid.touhoulittlemaid.client.renderer.MaidGeometry")) {
						// DynamicUniformStorage logs capacity changes even on a public blade. Count only
						// that specific engine diagnostic, and still inspect both logs for byte residue.
						boolean diagnostic = (path == null || path.replace('\\', '/').matches("logs/(latest|debug)\\.log"))
								&& trace.getFrames().stream().anyMatch(f -> f.getMethod().getType().getName()
										.equals("net.minecraft.client.renderer.DynamicUniformStorage")
										&& f.getMethod().getName().equals("writeUniform"))
								&& trace.getFrames().stream().anyMatch(f -> f.getMethod().getType().getName()
										.startsWith("org.apache.logging.log4j."));
						if (!diagnostic) throw new AssertionError("Client file write from " + type + " to " + path);
						resizeMessages++;
						continue;
					}
					if (type.startsWith("dev.engine_room.flywheel.api.skin.") ||
							type.startsWith("com.elfmcys.ysm.client.render.gpu.") ||
							type.startsWith("cn.sh1rocu.tacz.compat.meshloader.render.ShaderMesh") ||
							type.startsWith("com.tacz.guns.client.renderer.item.ItemSkins"))
						throw new AssertionError("Client file write from " + type + " to " + path);
				}
			}
		}
		var expected = instances ? instanceReceipts(file) : switch (file.getFileName().toString()) {
			case "ViewerA.jfr" -> Set.of("ViewerA.receipt0", "ViewerA.receipt1", "ViewerA.receipt2");
			case "ViewerB.jfr" -> Set.of("ViewerB.receipt0", "ViewerB.receipt1", "ViewerB.receipt2",
					"ViewerB.receipt3", "ViewerB.receipt4", "ViewerB.receipt5", "ViewerB.receipt6");
			case "Rejoin3.jfr" -> Set.of("ViewerA.receipt3", "ViewerA.receipt4");
			case "Rejoin5.jfr" -> Set.of("ViewerA.receipt5", "ViewerA.receipt6");
			default -> throw new AssertionError("Unknown recording");
		};
		if (!receipts.equals(expected)) throw new AssertionError("Missing known writes in " + file + " " + receipts);
		System.out.println("PROTECTED_WRITE_PASS " + file.getFileName() + " writes=" + writes +
				" paths=" + paths.size() + " controls=" + receipts.size() + " actorResizeFrames=" + resizeMessages);
		if (Boolean.getBoolean("verbose")) paths.forEach(System.out::println);
	}
}
