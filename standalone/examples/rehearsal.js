// Each yield waits for the player. Choices return a zero-based index.
// Direction points to the light. RGB radiance is linear. Both renderers receive the same values.
lighting([.64,.52,.74], [2.4,1.95,1.45], .45);
const mare = actor("mare");
const partner = actor("partner");

mare.place(325, 508, 451, 8).play("wave").expression("happy").equip("none");
partner.place(655, 505, 426, -23).play("idle").expression("neutral");
yield line("line1");
partner.play("nod").expression("surprised");
mare.play("idle").expression("neutral");
yield line("line2");

mare.place(275, 508, 447, 15).expression("wink");
const answer = yield line("line3", [
    t("line4"), t("line5")
]);

if (answer === 0) {
    mare.place(342, 508, 451, 48).equip("default").play("tac:hold:pistol").expression("neutral");
    partner.play("idle").expression("happy");
    yield line("line6");
    mare.play("tac:aim:pistol");
    yield line("line7");
} else {
    partner.place(600, 508, 448, -10).expression("wink").play("wave");
    mare.play("nod").expression("surprised");
    yield line("line8");
    mare.play("wave").expression("happy");
    yield line("line9");
}

mare.place(318, 508, 445, 7).equip("none").play("nod").expression("happy");
partner.place(636, 508, 446, -12).expression("happy").play("wave");
yield line(answer === 0 ? "line10" : "line11");
unlock("rehearsal_clear");
