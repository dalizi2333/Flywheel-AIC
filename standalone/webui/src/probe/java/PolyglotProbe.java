import org.graalvm.polyglot.*;
import org.graalvm.polyglot.io.ByteSequence;
import java.util.HexFormat;

public final class PolyglotProbe {
    public static void main(String[] args) throws Exception {
        // (module (func (export "add") (param i32 i32) (result i32)
        //          local.get 0 local.get 1 i32.add))
        var bytes = HexFormat.of().parseHex(
            "0061736d0100000001070160027f7f017f030201000707010361646400000a09010700200020016a0b");
        try (var context = Context.newBuilder("js", "wasm").allowHostAccess(HostAccess.NONE).build()) {
            var source = Source.newBuilder("wasm", ByteSequence.create(bytes), "add.wasm").build();
            var module = context.eval(source);
            var instance = module.hasMember("exports") ? module : module.newInstance();
            var add = instance.getMember("exports").getMember("add");
            context.getBindings("js").putMember("wasmAdd", add);
            int result = context.eval("js", "wasmAdd(19, 23)").asInt();
            if (result != 42) throw new AssertionError(result);
            System.out.println("PASS Java -> JS -> Wasm -> Java: " + result);
        }
    }
}
