import com.elfmcys.ysm.model.BedrockGeometry;
import com.tacz.guns.compat.meshloader.core.PartModel;
import dev.djefrey.colorwheel.desktop.ActorMaterial;
import dev.engine_room.flywheel.api.render.Renderer;
import dev.engine_room.flywheel.render.gl.ActorMesh;
import dev.engine_room.flywheel.scene.Preset;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.zip.ZipFile;

class Check {
    static void require(boolean test, String msg) { if (!test) throw new AssertionError(msg); }
    public static void main(String[] args) throws Exception {
        System.out.println("JVM " + Runtime.version());
        require(Runtime.version().feature()==21, "runtime");
        Renderer renderer = ActorMesh::new;
        require(renderer != null && ActorMesh.class.getResource("/assets/flywheel/pose/solve.comp") != null, "GL backend");
        require(Preset.parse("tac:aim:pistol").armed(), "scene");
        require(ActorMaterial.fragment(Path.of(".")).contains("vec3 shadeActor"),"actor");
        var mesh = BedrockGeometry.read(new StringReader("""
          {"minecraft:geometry":[{"bones":[{"name":"Body","cubes":[{"size":[1,1,1],"uv":[0,0]}]}]}]}
          """),64,64,(x,y)->255,null);
        require(mesh.solidCount()==36,"YSM");
        var parts = PartModel.read(new StringReader("""
          {"minecraft:geometry":[{"description":{"texture_width":16,"texture_height":16},"bones":[
            {"name":"main","poly_mesh":{"positions":[[0,0,0],[1,0,0],[0,1,0]],"normals":[[0,0,1]],
            "uvs":[[0,0],[16,0],[0,16]],"polys":[[[0,0,0],[1,0,1],[2,0,2]]]}}
          ]}]}
          """));
        require(parts.parts().size()==1,"TaCZ");
        var seen = new HashSet<String>();
        for (Class<?> type : new Class<?>[]{Renderer.class, ActorMesh.class, Preset.class, ActorMaterial.class, BedrockGeometry.class, PartModel.class}) {
            Path bin = Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path src = bin.resolveSibling(bin.getFileName().toString().replace(".jar","-sources.jar"));
            try (var classes = new ZipFile(bin.toFile()); var sources = new ZipFile(src.toFile())) {
                int count=0;
                for (var entry : classes.stream().filter(e -> e.getName().endsWith(".class")).toList()) {
                    String name = entry.getName();
                    require(seen.add(name),"duplicate: "+name);
                    if(!name.contains("$")) require(sources.getEntry(name.replace(".class",".java"))!=null, "missing source: "+name);
                    byte[] bytes = classes.getInputStream(entry).readAllBytes();
                    require((bytes[7]&255)==65,"Java 21 "+name);
                    var constants = new String(bytes,StandardCharsets.ISO_8859_1);
                    for(String prefix:new String[]{"net/minecraft/","net/neoforged/","com/mojang/","org/cef/","org/jcef/"})
                        require(!constants.contains(prefix),name+" -> "+prefix);
                    Class.forName(name.substring(0,name.length()-6).replace('/','.'),false,Check.class.getClassLoader());
                    count++;
                }
                System.out.println(bin.getFileName()+" "+count+" classes and sources OK");
            }
        }
        System.out.println("JAVA_21_SIX_ARTIFACTS_PASS "+seen.size());
    }
}
