// Each yield waits for the player. Choices return a zero-based index.
const mare = actor("mare");
const partner = actor("partner");

mare.place(325, 508, 451, 8).play("wave").expression("happy").equip("none");
partner.place(655, 505, 426, -23).play("idle").expression("neutral");
yield say("Mare-io", "训练员，今天的彩排，我把发令枪也带来了！");
partner.play("nod").expression("surprised");
mare.play("idle").expression("neutral");
yield say("搭档", "等一下……如果你来发令，谁去跑第一棒？");

mare.place(275, 508, 447, 15).expression("wink");
const answer = yield choose("训练员", "离日落还有十分钟。先排哪一段？", [
    "试试发令动作", "让她们一起跑第一棒"
]);

if (answer === 0) {
    mare.place(342, 508, 451, 48).equip("default").play("tac:hold:pistol").expression("neutral");
    partner.play("idle").expression("happy");
    yield say("Mare-io", "正好。这把道具枪的握把上，还画了一个小小的我。");
    mare.play("tac:aim:pistol");
    yield say("Mare-io", "各就各位……预备！");
} else {
    partner.place(600, 508, 448, -10).expression("wink").play("wave");
    mare.play("nod").expression("surprised");
    yield say("搭档", "双人第一棒？那我们就得一起冲过终点了。");
    mare.play("wave").expression("happy");
    yield say("Mare-io", "说好了，谁也不许抢跑！");
}

mare.place(318, 508, 445, 7).equip("none").play("nod").expression("happy");
partner.place(636, 508, 446, -12).expression("happy").play("wave");
yield say("训练员", answer === 0 ? "枪声响起时，两个人都还在起跑线旁笑。" : "夕阳把两条影子拉得很长。她们同时迈出了第一步。");
