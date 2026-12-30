package flywheel.audit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Isolated fixture. No host imports, so missing dependencies must be reported by FML itself. */
@Mod("aic_load_check")
public final class LoadCheck {
    public LoadCheck(IEventBus mod) {
        mod.addListener(FMLLoadCompleteEvent.class, e -> {
            var mods = ModList.get();
            var groups = System.getProperty("aic.load.groups", "flywheel,flywheel_aic;tacz,tacz_aic;ysm_aic").split(";");
            int count = 0;
            var files = new java.util.HashSet<Object>();
            for (String group : groups) {
                var ids = group.split(",");
                var file = mods.getModFileById(ids[0]);
                if (file == null || !files.add(file)) throw new AssertionError("Missing or duplicated file for " + group);
                for (String id : ids) {
                    if (mods.getModContainerById(id).isEmpty() || file != mods.getModFileById(id))
                        throw new AssertionError("Expected " + id + " in " + group);
                    count++;
                }
            }
            for (var id : new String[]{"ysm", "yes_steve_model", "slashblade", "touhou_little_maid", "iris", "colorwheel"})
                if (mods.isLoaded(id)) throw new AssertionError("Unexpected dependency " + id);
            System.out.println("AIC_LOADER_PASS containers=" + count + " files=" + files.size());
        });
    }

    @Mod(value = "aic_load_check", dist = Dist.CLIENT)
    public static final class Client {
        private int ticks;
        public Client() {
            NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
                var mc = Minecraft.getInstance();
                if (mc.screen instanceof TitleScreen && mc.getOverlay() == null && ++ticks == 12) {
                    System.out.println("AIC_TITLE_PASS");
                    mc.stop();
                }
            });
        }
    }
}
