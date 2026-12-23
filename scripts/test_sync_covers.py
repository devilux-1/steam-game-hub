# 封面同步脚本中 URL 校验、分页读取与 WebP 转码的单元测试。
import io
import json
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from tempfile import TemporaryDirectory

from PIL import Image

from sync_covers import encode_variants, fetch_games, is_localizable_steam_cover


class SyncCoversTest(unittest.TestCase):
    """验证封面同步脚本的纯函数和本地 HTTP 分页读取。"""

    def test_steam_cover_requires_matching_appid(self):
        """只接受地址中包含对应 AppID 的 Steam 图床封面。"""
        self.assertTrue(
            is_localizable_steam_cover(
                "https://cdn.cloudflare.steamstatic.com/steam/apps/2183900/header.jpg", 2183900
            )
        )
        self.assertTrue(
            is_localizable_steam_cover(
                "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/3527290/hash/header.jpg?t=1",
                3527290,
            )
        )
        self.assertFalse(
            is_localizable_steam_cover(
                "https://cdn.cloudflare.steamstatic.com/steam/apps/2183900/header.jpg", 275850
            )
        )
        self.assertFalse(is_localizable_steam_cover("https://example.com/steam/apps/2183900/header.jpg", 2183900))
        self.assertFalse(is_localizable_steam_cover("http://cdn.cloudflare.steamstatic.com/steam/apps/2183900/header.jpg", 2183900))

    def test_encode_variants_writes_three_webp_widths(self):
        """把一张源图编码为 192、360、460 三档可读的 WebP 文件。"""
        source = Image.new("RGB", (460, 215), (30, 80, 180))
        buffer = io.BytesIO()
        source.save(buffer, format="JPEG", quality=90)
        with TemporaryDirectory() as tmp:
            out_dir = Path(tmp)
            paths = encode_variants(buffer.getvalue(), 12345, out_dir)
            self.assertEqual(
                {path.name for path in paths},
                {"12345-192.webp", "12345-360.webp", "12345-460.webp"},
            )
            for width, path in zip((192, 360, 460), paths):
                self.assertEqual(path.parent, out_dir)
                with Image.open(path) as image:
                    self.assertEqual(image.format, "WEBP")
                    self.assertEqual(image.width, width)
                    self.assertEqual(image.height, round(215 * width / 460))

    def test_fetch_games_follows_pagination(self):
        """按后端 total 继续翻页，直到取回全部游戏。"""
        pages = {
            1: {"code": 0, "data": {"list": [{"id": 1}, {"id": 2}], "total": 3}},
            2: {"code": 0, "data": {"list": [{"id": 3}], "total": 3}},
        }

        class Handler(BaseHTTPRequestHandler):
            """返回两页固定游戏列表的本地 HTTP 处理器。"""

            def do_GET(self):
                """按查询字符串中的 page 返回对应分页 JSON。"""
                page = int(self.path.split("page=")[1].split("&")[0])
                body = json.dumps(pages[page]).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, format, *args):
                """关闭测试 HTTP 服务的访问日志。"""
                return

        server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            games = fetch_games(f"http://127.0.0.1:{server.server_port}", 5)
        finally:
            server.shutdown()
            server.server_close()
        self.assertEqual([game["id"] for game in games], [1, 2, 3])


if __name__ == "__main__":
    unittest.main()
