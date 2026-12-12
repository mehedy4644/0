(function () {
  "use strict";

  // Keep the original bookmark-trigger check.
  let configIndex = -1;

  if (typeof window.ZXI_BOOKMARK_LOAD !== "undefined") {
    configIndex = 0;
  } else {
    for (let i = 1; i <= 500; i++) {
      if (typeof window["ZXI" + i + "_BOOKMARK_LOAD"] !== "undefined") {
        configIndex = i;
        break;
      }
    }
  }

  if (configIndex < 0) {
    console.error("Access Denied");
    return;
  }

  // The original script stores redirect settings in this remote text file.
  const configUrl =
    "https://zxi-file-loader.ah4734536.workers.dev/?file=name.txt";

  fetch(configUrl + "&_=" + Date.now(), { cache: "no-store" })
    .then(function (response) {
      if (!response.ok) {
        throw new Error("Redirect configuration request failed: " + response.status);
      }
      return response.text();
    })
    .then(function (text) {
      const lines = text
        .split(/\r?\n/)
        .map(function (line) {
          return line.trim();
        })
        .filter(Boolean);

      const selectedLine = lines[configIndex];
      if (!selectedLine) {
        throw new Error("No redirect configuration exists for this trigger.");
      }

      const values = selectedLine.match(/"([^"]+)"/g);
      if (!values || values.length < 3) {
        throw new Error("Redirect configuration is invalid.");
      }

      // Original format: "label" "redirect URL" "extra value".
      const redirectUrl = values[1].slice(1, -1);

      if (!/^https?:\/\//i.test(redirectUrl)) {
        throw new Error("The configured redirect URL is invalid.");
      }

      window.location.replace(redirectUrl);
    })
    .catch(function (error) {
      console.error("Redirect failed:", error);
    });
})();
