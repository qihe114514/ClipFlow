import { LyricPlayer } from "./lyric-player.js";
import { BackgroundRender, MeshGradientRenderer } from "./background.js";

function reportError(error) {
  const message = error instanceof Error ? error.message : String(error);
  window.clipFlowInitError = message;
  window.ClipFlowLyrics?.onError(message);
}

function reportBackgroundError(error) {
  const message = error instanceof Error ? error.message : String(error);
  window.ClipFlowLyrics?.onBackgroundError(message);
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
  player.setEnableBlur(true);
  player.setEnableScale(true);
  player.setEnableSpring(true);
  player.setAlignAnchor("center");
  player.setAlignPosition(0.5);
  player.getElement().style.setProperty("--amll-lp-font-size", "24px");
  player.getElement().style.setProperty("--lyric-line-padding-x", "12px");

  let background;
  try {
    background = BackgroundRender.new(MeshGradientRenderer);
    background.setFPS(45);
    background.setRenderScale(0.75);
    background.setFlowSpeed(0.35);
    background.setStaticMode(false);
    host.appendChild(background.getElement());
  } catch (error) {
    reportBackgroundError(error);
  }

  let lines = [];
  let position = 0;
  let playing = true;
  let lyricsVisible = false;
  let rendered = false;
  let fluid = false;
  let album = "";
  let albumGeneration = 0;
  let frameId = 0;
  let lastTime = performance.now();
  let lastTouchFilterSignature = "";
  let recenterTimer = 0;

  function stopFrameLoop() {
    cancelAnimationFrame(frameId);
    frameId = 0;
  }

  function startFrameLoop() {
    stopFrameLoop();
    lastTime = performance.now();
    function frame(now) {
      if (!rendered) return;
      const delta = Math.min(100, now - lastTime);
      lastTime = now;
      if (playing) position += delta;
      player.setCurrentTime(position);
      player.update(delta);
      preserveTouchBlur();
      frameId = requestAnimationFrame(frame);
    }
    frameId = requestAnimationFrame(frame);
  }

  function scheduleRecenter() {
    clearTimeout(recenterTimer);
    if (!rendered) return;
    recenterTimer = setTimeout(() => player.resetScroll(), 1600);
  }

  const lyricElement = player.getElement();
  let touchMode = false;
  function preserveTouchBlur() {
    if (!touchMode) return;
    const active = lyricElement.querySelector(".l.active, .i.active");
    const signature = active ? `${active.className}:${active.style.filter}` : "";
    if (signature === lastTouchFilterSignature) return;
    lastTouchFilterSignature = signature;
    lyricElement.querySelectorAll(".i,.l").forEach((line) => {
      line.style.setProperty("--clipflow-lyric-filter", line.style.getPropertyValue("filter") || "none");
    });
  }
  lyricElement.addEventListener("pointerdown", (event) => {
    touchMode = event.pointerType === "touch";
    lyricElement.classList.toggle("clipflow-touch", touchMode);
    preserveTouchBlur();
  }, { passive: true });
  lyricElement.addEventListener("touchstart", () => clearTimeout(recenterTimer), { passive: true });
  lyricElement.addEventListener("touchend", scheduleRecenter, { passive: true });
  lyricElement.addEventListener("touchcancel", scheduleRecenter, { passive: true });
  lyricElement.addEventListener("wheel", scheduleRecenter, { passive: true });
  player.addEventListener("line-click", (event) => {
    const startTime = Number(event.line?.getLine?.().startTime);
    if (!Number.isFinite(startTime)) return;
    position = startTime;
    player.setCurrentTime(position, true);
    player.resetScroll();
    window.ClipFlowLyrics?.onSeek(startTime);
  });

  function updateBackgroundVisibility() {
    if (!background) return;
    const element = background.getElement();
    element.style.display = fluid ? "block" : "none";
    if (fluid && playing) background.resume();
    else background.pause();
  }

  async function updateAlbum() {
    if (!background || !fluid || !album) return;
    const current = ++albumGeneration;
    try {
      await background.setAlbum(album);
      if (current !== albumGeneration) return;
      const renderer = background.getRenderer();
      renderer.isNoCover = false;
      if (renderer.isNoCover || !renderer.lastImageData) throw new Error("AMLL 背景封面解码失败");
      background.setHasLyric(lines.length > 0);
      updateBackgroundVisibility();
    } catch (error) {
      if (current === albumGeneration) reportBackgroundError(error);
    }
  }

  window.clipFlowLyrics = {
    setLines(value) {
      try {
        lines = JSON.parse(value);
        background?.setHasLyric(lines.length > 0);
        if (rendered) {
          player.setLyricLines(lines, position);
          player.setCurrentTime(position, true);
          player.update(0);
        }
      } catch (error) {
        reportError(error);
      }
    },
    setLyricsVisible(value) {
      const visible = Boolean(value);
      lyricsVisible = visible;
      clearTimeout(recenterTimer);
      if (visible && !rendered) {
        host.appendChild(lyricElement);
        rendered = true;
        player.setLyricLines(lines, position);
        player.onResize();
        player.setCurrentTime(position, true);
        player.update(0);
        startFrameLoop();
      } else if (!visible && rendered) {
        rendered = false;
        stopFrameLoop();
        lyricElement.remove();
      }
      if (background) background.setHasLyric(visible && lines.length > 0);
    },
    setPosition(value, allowDriftCorrection = false) {
      const next = Math.max(0, Number(value) || 0);
      const drift = Math.abs(next - position);
      const jumped = drift > 1000 || (allowDriftCorrection && drift > 150);
      // Normal ticks follow the local clock; only a real seek should replace
      // the renderer's timeline in the middle of a frame.
      if (jumped) position = next;
      if (jumped && rendered) player.setCurrentTime(position, true);
      lastTime = performance.now();
    },
    setPlaying(value) {
      playing = Boolean(value);
      if (!playing) player.setCurrentTime(position, true);
      if (playing) player.resume();
      else player.pause();
      updateBackgroundVisibility();
      lastTime = performance.now();
    },
    setBackground(value) {
      try {
        const settings = typeof value === "string" ? JSON.parse(value) : value;
        fluid = settings.mode === "fluid" && Boolean(background);
        album = typeof settings.album === "string" ? settings.album : "";
        updateBackgroundVisibility();
        updateAlbum();
      } catch (error) {
        reportBackgroundError(error);
      }
    },
    setSettings(value) {
      try {
        const settings = typeof value === "string" ? JSON.parse(value) : value;
        player.setEnableBlur(settings.blur !== false);
        player.setEnableScale(settings.scale !== false);
        player.setEnableSpring(settings.spring !== false);
        player.setWordFadeWidth(Number(settings.wordFadeWidth) || 0.5);
        lyricElement.style.setProperty("--amll-lp-font-size", `${Number(settings.fontSize) || 24}px`);
        lyricElement.style.fontWeight = String(Number(settings.fontWeight) || 700);
        if (rendered) {
          player.onResize();
          player.rebuildLyricView(position);
          player.setCurrentTime(position, true);
          player.update(0);
        }
      } catch (error) {
        reportError(error);
      }
    },
    dispose() {
      rendered = false;
      lyricsVisible = false;
      stopFrameLoop();
      clearTimeout(recenterTimer);
      albumGeneration++;
      player.dispose();
      background?.dispose();
    },
  };
  window.amllReady = true;
  window.ClipFlowLyrics?.onReady();
} catch (error) {
  reportError(error);
}
