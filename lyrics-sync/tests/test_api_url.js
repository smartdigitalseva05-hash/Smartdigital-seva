"use strict";

const assert = require("node:assert/strict");
const { normalizeApiBase } = require("../api-url.js");

const validCases = [
  ["https://api.example.com", "https://api.example.com"],
  ["  HTTPS://API.Example.COM/  ", "https://api.example.com"],
  ["https://api.example.com:443/", "https://api.example.com"],
  ["https://api.example.com:8443", "https://api.example.com:8443"],
  ["https://[::1]:8443/", "https://[::1]:8443"],
];

for (const [input, expected] of validCases) {
  assert.equal(normalizeApiBase(input), expected, "normalizes " + input);
}

const invalidCases = [
  "",
  "   ",
  null,
  "not a URL",
  "http://api.example.com",
  "javascript:alert(1)",
  "https://",
  "https://user:pass@api.example.com",
  "https://@api.example.com",
  "https://api.example.com/api",
  "https://api.example.com/?token=secret",
  "https://api.example.com/#fragment",
];

for (const input of invalidCases) {
  assert.throws(() => normalizeApiBase(input), Error, "rejects " + String(input));
}

console.log("API URL validation passed: " + validCases.length + " valid and " + invalidCases.length + " invalid cases.");
