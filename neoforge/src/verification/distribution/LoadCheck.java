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
            for (var id : new String[]{"flywheel", "flywheel_aic", "tacz", "tacz_aic", "ysm_aic"})
                if (mods.getModContainerById(id).isEmpty()) throw new AssertionError("Missing container " + id);
            for (var id : new String[]{"ysm", "yes_steve_model", "iris", "colorwheel"})
                if (mods.isLoaded(id)) throw new AssertionError("Unexpected dependency " + id);
            if (mods.getModFileById("flywheel") != mods.getModFileById("flywheel_aic")
                    || mods.getModFileById("tacz") != mods.getModFileById("tacz_aic"))
                throw new AssertionError("Expected two IDs from one file per dual-ID mod");
            System.out.println("AIC_LOADER_PASS containers=5 files=3");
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
