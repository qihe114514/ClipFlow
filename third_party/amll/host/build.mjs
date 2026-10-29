import { build } from "esbuild";
import { createRequire } from "node:module";
import { dirname, resolve } from "node:path";

const require = createRequire(import.meta.url);
const dependencies = new Map(
  ["@ungap/structured-clone", "bezier-easing", "gl-matrix"].map((name) => [
    name,
    dirname(require.resolve(name === "@ungap/structured-clone" ? `${name}/package.json` : name)),
  ]),
);

await build({
  entryPoints: ["main.js"],
  bundle: true,
  format: "iife",
  minify: true,
  legalComments: "inline",
  loader: { ".ts": "ts", ".js": "ts", ".css": "css", ".glsl": "text" },
  define: { "import.meta.env.DEV": "false" },
  outfile: "../../../app/src/main/assets/amll/amll.js",
  plugins: [{
    name: "clipflow-host-dependencies",
    setup(context) {
      context.onResolve({ filter: /^(@ungap\/structured-clone|bezier-easing|gl-matrix)$/ }, (args) => ({
        path: args.path === "@ungap/structured-clone"
          ? resolve(dependencies.get(args.path), "esm/index.js")
          : require.resolve(args.path, { paths: [dependencies.get(args.path)] }),
      }));
    },
  }],
});
