import { LyricPlayer } from "@applemusic-like-lyrics/core";

const player = new LyricPlayer();
const host = document.getElementById("lyrics");
host.appendChild(player.getElement());
player.setEnableBlur(false);
player.setEnableScale(true);
player.setEnableSpring(true);
player.setAlignAnchor("center");
let lines = [];
let position = 0;
let playing = true;
let frameId = 0;
let generation = 0;
let lastTime = performance.now();

function restartFrameLoop() {
  cancelAnimationFrame(frameId);
  const current = ++generation;
  lastTime = performance.now();
  function frame(now) {
    if (current !== generation) return;
    const delta = Math.min(100, now - lastTime);
    lastTime = now;
    if (playing) position += delta;
    player.setCurrentTime(position);
    player.update(delta);
    frameId = requestAnimationFrame(frame);
  }
  frameId = requestAnimationFrame(frame);
}
player.getElement().addEventListener("click", () => {
  const line = lines.find((item) => item.startTime <= position && position <= item.endTime);
  if (line && window.ClipFlowLyrics) window.ClipFlowLyrics.onSeek(line.startTime);
});
window.clipFlowLyrics = {
  setLines(value) {
    lines = JSON.parse(value);
    player.setLyricLines(lines, position);
    player.setCurrentTime(position, true);
    player.update(0);
    restartFrameLoop();
  },
  setPosition(value) {
    position = Math.max(0, Number(value) || 0);
    player.setCurrentTime(position, true);
    lastTime = performance.now();
  },
  setPlaying(value) {
    playing = Boolean(value);
    if (playing) player.resume();
    else player.pause();
    lastTime = performance.now();
  },
};
window.amllReady = true;
