import { LyricPlayer } from "./lyric-player.js";

function reportError(error) {
  const message = error instanceof Error ? error.message : String(error);
  window.clipFlowInitError = message;
  window.ClipFlowLyrics?.onError(message);
}

window.addEventListener("error", (event) => reportError(event.error || event.message));
window.addEventListener("unhandledrejection", (event) => reportError(event.reason));

try {
  const player = new LyricPlayer();
  const host = document.getElementById("lyrics");
  const viewportHeight = Number(new URLSearchParams(location.search).get("viewportHeight"));
  if (viewportHeight > 0) {
    document.documentElement.style.height = `${viewportHeight}px`;
    document.body.style.height = `${viewportHeight}px`;
    host.style.height = `${viewportHeight}px`;
  }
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
      try {
        lines = JSON.parse(value);
        player.setLyricLines(lines, position);
        player.setCurrentTime(position, true);
        player.update(0);
        restartFrameLoop();
      } catch (error) {
        reportError(error);
      }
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
    setSettings(value) {
      try {
        const settings = typeof value === "string" ? JSON.parse(value) : value;
        player.setEnableBlur(Boolean(settings.blur));
        player.setEnableScale(settings.scale !== false);
        player.setEnableSpring(settings.spring !== false);
        player.setWordFadeWidth(Number(settings.wordFadeWidth) || 0.5);
        player.getElement().style.setProperty("--amll-lp-font-size", `${Number(settings.fontSize) || 32}px`);
        player.getElement().style.fontWeight = String(Number(settings.fontWeight) || 700);
        player.onResize();
        player.rebuildLyricView(position);
        player.setCurrentTime(position, true);
        player.update(0);
      } catch (error) {
        reportError(error);
      }
    },
  };
  window.amllReady = true;
  window.ClipFlowLyrics?.onReady();
} catch (error) {
  reportError(error);
}
