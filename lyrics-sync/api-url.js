"use strict";

function normalizeApiBase(value) {
  const raw = String(value == null ? "" : value).trim();
  if (!raw) {
    throw new Error("Enter the HTTPS AI server address first.");
  }

  let parsed;
  try {
    parsed = new URL(raw);
  } catch (_) {
    throw new Error("Enter a valid HTTPS server address, such as https://your-app.onrender.com.");
  }

  const authority = raw.match(/^https:\/\/([^/?#]*)/i);
  const hasUserInfo = authority && authority[1].includes("@");
  if (parsed.protocol !== "https:" || !parsed.hostname || parsed.origin === "null") {
    throw new Error("The AI server address must use HTTPS.");
  }
  if (parsed.username || parsed.password || hasUserInfo) {
    throw new Error("Do not include a username or password in the AI server address.");
  }
  if (parsed.pathname !== "/" || parsed.search || parsed.hash) {
    throw new Error("Enter only the server address, without a path, query, or fragment.");
  }

  return parsed.origin;
}

if (typeof module === "object" && module.exports) {
  module.exports = { normalizeApiBase };
}
if (typeof window !== "undefined") {
  window.LyricsSyncUrl = { normalizeApiBase };
}
