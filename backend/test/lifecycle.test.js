import test from "node:test";
import assert from "node:assert/strict";
import { createServer } from "node:http";
import { closeServerAndRepository, parsePort } from "../src/lifecycle.js";

test("PORT accepts valid TCP ports and rejects invalid values", () => {
  assert.equal(parsePort("8080"), 8080);
  assert.equal(parsePort(65535), 65535);
  for (const value of ["0", "-1", "65536", "1.5", "abc", ""]) {
    assert.throws(() => parsePort(value), /between 1 and 65535/);
  }
});

test("graceful shutdown stops the HTTP server before closing the repository", async () => {
  const server = createServer((_request, response) => response.end("ok"));
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  let repositoryClosed = 0;
  await closeServerAndRepository({
    server,
    repository: { async close() { repositoryClosed += 1; } },
    timeoutMs: 1000
  });
  assert.equal(repositoryClosed, 1);
  assert.equal(server.listening, false);
});

test("graceful shutdown validates its dependencies", async () => {
  await assert.rejects(
    closeServerAndRepository({ server: {}, repository: { async close() {} } }),
    /HTTP server/
  );
  await assert.rejects(
    closeServerAndRepository({ server: { close() {} }, repository: {} }),
    /repository/
  );
});
