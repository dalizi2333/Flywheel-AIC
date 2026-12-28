// JDK 25 source launcher, run after the clients have closed. JFR records paths and stacks, never payloads.
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import jdk.jfr.consumer.RecordingFile;

class WriteAudit {
	public static void main(String[] args) throws Exception {
		if (args.length != 2 && args.length != 4) throw new IllegalArgumentException("Expected both clients plus any rejoins");
		var names = new HashSet<String>();
		for (String arg : args) {
			var file = Path.of(arg);
			if (!names.add(file.getFileName().toString())) throw new AssertionError("Duplicate recording");
			inspect(file, args.length == 2);
		}
	}

	static Set<String> instanceReceipts(Path file) {
		String role = file.getFileName().toString().replace(".jfr", "");
		if (!role.equals("ViewerA") && !role.equals("ViewerB")) throw new AssertionError("Unknown client");
		var expected = new HashSet<String>();
		int last = java.nio.file.Files.isRegularFile(file.getParent().getParent().resolve("observers")) ? 9 : 5;
		for (int phase = 0; phase <= last; phase++) expected.add(role + ".receipt" + phase);
		return expected;
	}

	static void inspect(Path file, boolean instances) throws Exception {
		int writes = 0;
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
				if (path != null && path.matches(".*Viewer[AB]\\.receipt[0-9]")) receipts.add(Path.of(path).getFileName().toString());
				var trace = event.getStackTrace();
				if (trace == null) throw new AssertionError("Missing FileWrite stack");
				for (var frame : trace.getFrames()) {
					var type = frame.getMethod().getType().getName();
					if (type.startsWith("dev.engine_room.flywheel.api.skin.") ||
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
				" paths=" + paths.size() + " controls=" + receipts.size());
		if (Boolean.getBoolean("verbose")) paths.forEach(System.out::println);
	}
}
