#!/usr/bin/env python3
"""
Imitação da Cloudflare Access à frente de um LubeLogger de teste (só para testes).

  porta 8081  sem o service token (ou o cabeçalho personalizado) responde 401 em HTML,
              como o Access com «Return 401 Response»; com ele, passa o pedido ao LubeLogger.
  porta 8082  sem o token redireciona (302) para uma página de login em 8083, em /cdn-cgi/access/login.
  porta 8083  página de login: responde 200 em text/html a qualquer caminho.

Uso: fake_access.py --upstream http://127.0.0.1:8090 --id ID --secret SEGREDO --header X-Access-Token --value VALOR
"""
import argparse, http.client, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

HOP = {"connection", "keep-alive", "transfer-encoding", "upgrade", "te", "trailer", "proxy-authorization", "host", "content-length"}
LOGIN_PAGE = b"<!DOCTYPE html><html><head><title>Sign in - Cloudflare Access</title></head><body><form>login</form></body></html>"
DENIED_PAGE = b"<!DOCTYPE html><html><head><title>Forbidden</title></head><body>Access denied by Cloudflare Access</body></html>"


def make_handler(cfg, on_fail):
    class Proxy(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, *a):  # silencioso: os testes leem as asserções, não o terminal
            pass

        def authorised(self):
            h = {k.lower(): v for k, v in self.headers.items()}
            cf = h.get("cf-access-client-id") == cfg.id and h.get("cf-access-client-secret") == cfg.secret
            custom = cfg.header and h.get(cfg.header.lower()) == cfg.value
            return cf or custom

        def send(self, code, body, ctype="text/html; charset=utf-8", extra=None):
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            for k, v in (extra or {}).items():
                self.send_header(k, v)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Server", "cloudflare")
            self.end_headers()
            self.wfile.write(body)

        def forward(self):
            n = int(self.headers.get("Content-Length") or 0)
            body = self.rfile.read(n) if n else None
            up = urlsplit(cfg.upstream)
            conn = http.client.HTTPConnection(up.hostname, up.port, timeout=30)
            headers = {k: v for k, v in self.headers.items()
                       if k.lower() not in HOP and not k.lower().startswith("cf-access-") and k.lower() != (cfg.header or "").lower()}
            conn.request(self.command, self.path, body=body, headers=headers)
            r = conn.getresponse()
            data = r.read()
            self.send_response(r.status)
            for k, v in r.getheaders():
                if k.lower() not in HOP:
                    self.send_header(k, v)
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            conn.close()

        def handle_any(self):
            if self.authorised():
                return self.forward()
            n = int(self.headers.get("Content-Length") or 0)
            if n:
                self.rfile.read(n)
            on_fail(self)

        do_GET = do_POST = do_PUT = do_DELETE = handle_any

    return Proxy


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--upstream", required=True)
    p.add_argument("--id", required=True)
    p.add_argument("--secret", required=True)
    p.add_argument("--header", default="")
    p.add_argument("--value", default="")
    p.add_argument("--host", default="127.0.0.1")
    cfg = p.parse_args()

    def deny_401(h):
        h.send(401, DENIED_PAGE)

    def redirect_login(h):
        h.send(302, b"", extra={"Location": f"http://{cfg.host}:8083/cdn-cgi/access/login/lubelogger?redirect_url={h.path}"})

    class LoginPage(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        def log_message(self, *a): pass
        def handle_any(self):
            n = int(self.headers.get("Content-Length") or 0)
            if n:
                self.rfile.read(n)
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(LOGIN_PAGE)))
            self.end_headers()
            self.wfile.write(LOGIN_PAGE)
        do_GET = do_POST = do_PUT = do_DELETE = handle_any

    servers = [
        ThreadingHTTPServer((cfg.host, 8081), make_handler(cfg, deny_401)),
        ThreadingHTTPServer((cfg.host, 8082), make_handler(cfg, redirect_login)),
        ThreadingHTTPServer((cfg.host, 8083), LoginPage),
    ]
    for s in servers[1:]:
        threading.Thread(target=s.serve_forever, daemon=True).start()
    print("fake_access: 8081 (401 HTML), 8082 (redireciona), 8083 (login)", flush=True)
    servers[0].serve_forever()


if __name__ == "__main__":
    main()
