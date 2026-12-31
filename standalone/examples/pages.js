// Each button appears in the GUI, the console and tools/list for this page.
// Extra tools may return a result or issue one host command. Only the active page can invoke them.
const subtitle = t("title");
// Page overrides only affect the GUI layer. F7 previews modes and Shift+F7 restores the script.
const home = {title: subtitle, subtitle: "GOLDEN HOUR  ·  MARE-IO",
    filter: {mode: 1, strength: state.page === "story" ? 0.65 : 0.9}};
const back = () => button("return", t(state.chapter ? "returnStory" : "back"),
    {page: state.chapter ? "story" : "title"});

if (state.page === "title") {
    button("start", t("start"), {start: state.chapters[0]});
    button("chapters", t("chapters"), {page: "chapters"});
    button("saves", t("saves"), {mode: "load"});
    button("settings", t("settings"), {page: "settings"});
    button("journal", t("journal"), {page: "journal"});
    return home;
}

if (state.page === "journal") {
    const {history = [], offset = 0, more, voiceEnabled} = state;
    history.slice(0, 3).forEach((line, index) => {
        const number = String(offset + index + 1).padStart(2, "0");
        const label = t(line.voiced ? "replay" : "readLine") + " " + number;
        const detail = t(line.chapter) + "  ·  " + t("step") + line.step + t("suffix");
        const command = !line.voiced ? {message: line.text}
                      : voiceEnabled ? {replay: line.id} : {message: t("voiceOffHint")};
        button("history_" + (index + 1), label, command, detail);
    });
    if (more) button("older", t("older"), {journal: offset + 3});
    else if (offset) button("latest", t("latest"), {journal: 0});
    back();
    return {title: t("journal"), subtitle: history.length ? subtitle : t("uiHistoryEmpty"),
        filter: {mode: 3, strength: 0.73}};
}

if (state.page === "chapters") {
    for (const id of state.chapters) {
        button("chapter_" + id, t(id), {start: id}, t(id + "Hint"));
    }
    tool("chapter_info", t("chapterInfo"), {id: state.chapters},
        ({id}) => ({result: {id, title: t(id), description: t(id + "Hint")}}));
    tool("play_chapter", t("jump"), {id: state.chapters}, ({id}) => ({start: id}));
    back();
    return {title: t("chapters"), subtitle};
}

const syncLabel = sync => t({vsync:"vsync", vrr:"vrr", off:"off"}[sync]);
const fpsLabel = value => value === 0 ? t("noCap") : value + " FPS";
const resolutionLabel = value => value === "auto" ? t("automatic") : value.replace("x", " × ");
if (state.page === "settings") {
    const {locales, locale, scale} = state;
    const next = locales[(locales.indexOf(locale) + 1) % locales.length];
    button("language", t("language"), {locale: next}, locale === "zh-CN" ? "简体中文" : "English");
    button("text_size", t("textSize"), {scale: scale === 1 ? 1.15 : 1}, t(scale === 1 ? "normal" : "large"));
    button("voice", t("voice"), {voice: !state.voiceEnabled}, t(state.voiceEnabled ? "on" : "off"));
    if (state.display) button("display", t("display"), {page: "display"},
        syncLabel(state.display.sync) + "  ·  " + fpsLabel(state.display.fps));
    tool("set_language", t("setLang"), {locale: locales}, ({locale}) => ({locale}));
    back();
    return {title: t("settings"), subtitle};
}

if (state.page === "display") {
    const {sync, fps, backgroundFps} = state.display;
    const modes = ["vsync", "vrr", "off"];
    const caps = [0, 30, 60, 90, 120, 144, 165, 240];
    const background = [15, 30, 60];
    const cycle = (name, label, key, values, detail) => {
        const next = values[(values.indexOf(state.display[key]) + 1) % values.length];
        button(name, t(label), {display: {...state.display, [key]: next}}, detail);
    };
    cycle("cycle_sync", "sync", "sync", modes, syncLabel(sync));
    cycle("cycle_fps", "cap", "fps", caps, fpsLabel(fps));
    cycle("cycle_background", "backgroundCap", "backgroundFps", background, fpsLabel(backgroundFps));
    if (state.window) button("video", t("video"), {page: "video"}, resolutionLabel(state.window.resolution));
    button("return", t("back"), {page: "settings"});
    tool("set_display", t("setDisplay"), {sync: modes, fps: caps.map(String), background_fps: background.map(String)},
        args => ({display: {sync: args.sync, fps: Number(args.fps), backgroundFps: Number(args.background_fps)}}));
    return {title: t("display"), subtitle: t("cycleHint")};
}

if (state.page === "video") {
    const {fullscreen, resolution} = state.window;
    const sizes = ["auto", "960x540", "1280x720", "1600x900", "1920x1080", "2560x1440", "3840x2160"];
    const next = sizes[(sizes.indexOf(resolution) + 1) % sizes.length];
    button("toggle_fullscreen", t("windowMode"), {window: {fullscreen: !fullscreen, resolution}},
        t(fullscreen ? "borderless" : "windowed"));
    button("cycle_resolution", t("resolution"), {window: {fullscreen, resolution: next}}, resolutionLabel(resolution));
    button("return", t("back"), {page: "display"});
    tool("set_window", t("setWindow"), {fullscreen: ["false", "true"], resolution: sizes},
        args => ({window: {fullscreen: args.fullscreen === "true", resolution: args.resolution}}));
    return {title: t("video"), subtitle: t("cycleHint")};
}

if (state.page === "saves") {
    const writing = state.mode === "save";
    for (let i = 1; i <= 3; i++) {
        const slot = state.slots[i];
        const detail = slot ? t(slot.chapter) + "  ·  " + t("step") + slot.step + t("suffix") : t("empty");
        const command = writing ? (slot ? {page: "overwrite_" + i} : {save: i})
                                : (slot ? {load: i} : {message: t("emptyHint")});
        button("slot_" + i, t("slot") + " 0" + i, command, detail);
    }
    tool("slot_info", t("loadHint"), {slot: ["1", "2", "3"]},
        ({slot}) => ({result: {slot, save: state.slots[slot] ?? null}}));
    if (state.chapter) button("switch_mode", t(writing ? "saves" : "save"), {mode: writing ? "load" : "save"});
    back();
    return {title: t(writing ? "save" : "saves"), subtitle};
}

if (/^overwrite_[123]$/.test(state.page)) {
    const index = Number(state.page.slice(-1));
    button("cancel", t("cancel"), {page: "saves"});
    button("confirm_save", t("overwrite"), {save: index}, t("slot") + " 0" + index);
    return {title: t("confirm"), subtitle};
}

if (state.page === "story") {
    button("save_menu", t("save"), {mode: "save"});
    button("preferences", t("settings"), {page: "settings"});
    button("home", t("home"), {page: "title"});
    return home;
}

throw Error("Unknown page " + state.page);
