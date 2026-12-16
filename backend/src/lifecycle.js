export function parsePort(value = process.env.PORT ?? "8080") {
  const port = typeof value === "number" ? value : Number(value);
  if (!Number.isInteger(port) || port < 1 || port > 65535) {
    throw new Error("PORT must be an integer between 1 and 65535.");
  }
  return port;
}

export async function closeServerAndRepository({ server, repository, timeoutMs = 10_000 }) {
  if (!server || typeof server.close !== "function") throw new TypeError("A valid HTTP server is required.");
  if (!repository || typeof repository.close !== "function") throw new TypeError("A valid repository is required.");
  if (!Number.isSafeInteger(timeoutMs) || timeoutMs < 1) throw new TypeError("A positive shutdown timeout is required.");

  let timedOut = false;
  let timer;
  const closePromise = new Promise((resolve, reject) => {
    server.close((error) => error ? reject(error) : resolve());
    server.closeIdleConnections?.();
    timer = setTimeout(() => {
      timedOut = true;
      server.closeAllConnections?.();
    }, timeoutMs);
    timer.unref?.();
  });

  try {
    await closePromise;
  } finally {
    if (timer) clearTimeout(timer);
    await repository.close();
  }
  if (timedOut) throw new Error("HTTP server required forced connection closure during shutdown.");
}
