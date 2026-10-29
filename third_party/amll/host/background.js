import type { AbstractBaseRenderer, BaseRenderer } from "../src/bg-render/base.ts";
export { MeshGradientRenderer } from "../src/bg-render/mesh-renderer/index.ts";

export class BackgroundRender implements AbstractBaseRenderer {
  private element: HTMLCanvasElement;
  private renderer: BaseRenderer;

  constructor(renderer: BaseRenderer, canvas: HTMLCanvasElement) {
    this.renderer = renderer;
    this.element = canvas;
    canvas.style.pointerEvents = "none";
    canvas.style.zIndex = "-1";
    canvas.style.contain = "strict";
  }

  static new(type: { new(canvas: HTMLCanvasElement): BaseRenderer }): BackgroundRender {
    const canvas = document.createElement("canvas");
    return new BackgroundRender(new type(canvas), canvas);
  }

  setRenderScale(scale: number) { this.renderer.setRenderScale(scale); }
  setFlowSpeed(speed: number) { this.renderer.setFlowSpeed(speed); }
  setStaticMode(enable: boolean) { this.renderer.setStaticMode(enable); }
  setFPS(fps: number) { this.renderer.setFPS(fps); }
  pause() { this.renderer.pause(); }
  resume() { this.renderer.resume(); }
  setLowFreqVolume(volume: number) { this.renderer.setLowFreqVolume(volume); }
  setHasLyric(hasLyric: boolean) { this.renderer.setHasLyric(hasLyric); }
  setAlbum(albumSource: string | HTMLImageElement | HTMLVideoElement, isVideo?: boolean) {
    return this.renderer.setAlbum(albumSource, isVideo);
  }
  getRenderer() { return this.renderer; }
  getElement() { return this.element; }
  dispose() { this.renderer.dispose(); this.element.remove(); }
}
