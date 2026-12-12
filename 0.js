(async function () {
  "use strict";

  const CONFIG_URL =
    "https://zxi-file-loader.ah4734536.workers.dev/?file=name.txt";

  try {
    const response = await fetch(CONFIG_URL + Date.now(), {
      cache: "no-store"
    });

    if (!response.ok) {
      throw new Error("Configuration request failed: HTTP " + response.status);
    }

    const lines = (await response.text())
      .split(/\r?\n/)
      .map(function (line) {
        return line.trim();
      })
      .filter(Boolean);

    // The original script uses configuration row 0 when ZXI_BOOKMARK_LOAD is enabled.
    const fields = lines[0] && lines[0].match(/"([^"]+)"/g);

    if (!fields || fields.length < 3) {
      throw new Error("The first configuration row is missing or invalid.");
    }

    const destination = fields[1].slice(1, -1);
    const target = new URL(destination, window.location.href);

    if (target.protocol !== "http:" && target.protocol !== "https:") {
      throw new Error("The configured redirect URL is not HTTP or HTTPS.");
    }

    window.location.replace(target.href);
  } catch (error) {
    console.error("[ZXI] Redirect failed:", error);
  }
})();
