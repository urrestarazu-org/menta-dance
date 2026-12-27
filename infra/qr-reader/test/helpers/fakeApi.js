"use strict";
const http = require("node:http");

/**
 * Local HTTP server that plays the check-in API in tests.
 *
 * `respond(req, body, res, callNumber)` decides each answer; every request is
 * recorded in `requests` (method, url, headers, parsed body).
 */
async function startFakeApi(respond) {
  const requests = [];
  const sockets = new Set();
  const server = http.createServer((req, res) => {
    const chunks = [];
    req.on("data", (chunk) => chunks.push(chunk));
    req.on("end", () => {
      const raw = Buffer.concat(chunks).toString("utf8");
      let body = null;
      try { body = JSON.parse(raw); } catch { /* keep null */ }
      requests.push({ method: req.method, url: req.url, headers: req.headers, raw, body });
      respond(req, body, res, requests.length);
    });
  });
  server.on("connection", (socket) => {
    sockets.add(socket);
    socket.on("close", () => sockets.delete(socket));
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  return {
    url: `http://127.0.0.1:${port}`,
    port,
    requests,
    close: () => new Promise((resolve) => {
      for (const socket of sockets) socket.destroy();
      server.close(resolve);
    }),
  };
}

/** Sends a problem+json answer like the API does. */
function problem(res, status, code, headers = {}) {
  res.writeHead(status, { "Content-Type": "application/problem+json", ...headers });
  res.end(JSON.stringify({
    type: `https://menta.dance/problems/${code.toLowerCase()}`,
    title: "x",
    status,
    detail: "detalle del servidor",
    code,
  }));
}

/** A port nobody listens on (connection refused). */
async function closedPort() {
  const server = http.createServer();
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  await new Promise((resolve) => server.close(resolve));
  return port;
}

module.exports = { startFakeApi, problem, closedPort };
