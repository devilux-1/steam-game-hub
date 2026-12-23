#!/usr/bin/env python3
"""把 Steam 游戏封面下载并转成三档 WebP，供 Nginx 同源静态读取。"""
import argparse
import io
import json
import os
import re
import sys
from pathlib import Path
from urllib.parse import urlparse
from urllib.request import Request, urlopen

from PIL import Image, ImageOps

# 与前端 src/utils/image.js 保持一致：192 供库列表，360 供卡片，460 供详情。
COVER_WIDTHS = (192, 360, 460)
QUALITY_BY_WIDTH = {192: 76, 360: 78, 460: 80}

# 头图源文件通常只有几十 KiB，超过该体积视为异常响应，避免耗尽磁盘或内存。
MAX_IMAGE_BYTES = 8 * 1024 * 1024
MAX_IMAGE_PIXELS = 20_000_000
USER_AGENT = "steam-game-hub-cover-sync/1.0"
STEAM_STATIC_HOST_SUFFIX = ".steamstatic.com"
LEGACY_STEAM_HOST = "steamcdn-a.akamaihd.net"


def is_steam_cdn_host(hostname: str) -> bool:
    """
    判断主机名是否属于允许下载的 Steam 封面图床。
    请求参数：hostname —— URL 主机名，非空字符串
    返回参数：属于 steamstatic.com 子域或旧版 akamaihd 图床时为 True
    """
    host = (hostname or "").lower()
    return host.endswith(STEAM_STATIC_HOST_SUFFIX) or host == LEGACY_STEAM_HOST


def is_steam_cdn_url(url: str) -> bool:
    """
    判断完整地址是否指向受信任的 HTTPS Steam 图床。
    请求参数：url —— 待校验地址，可为空字符串
    返回参数：协议为 https 且主机受信任时为 True
    """
    try:
        parsed = urlparse(url)
        return parsed.scheme == "https" and is_steam_cdn_host(parsed.hostname or "")
    except ValueError:
        return False


def is_localizable_steam_cover(cover_url: object, appid: object) -> bool:
    """
    判断封面是否可由本地 WebP 承接：必须是匹配该 AppID 的 Steam 官方图床地址。
    请求参数：cover_url —— 原始封面地址，可为 None；appid —— Steam AppID，可为整数、字符串或 None
    返回参数：地址可信且路径包含对应 AppID 时为 True，否则为 False
    """
    if not isinstance(cover_url, str):
        return False
    raw_appid = str(appid if appid is not None else "").strip()
    if not re.fullmatch(r"\d+", raw_appid) or int(raw_appid) <= 0:
        return False
    try:
        parsed = urlparse(cover_url)
        if parsed.scheme != "https" or not is_steam_cdn_host(parsed.hostname or ""):
            return False
        return f"/steam/apps/{raw_appid}/" in parsed.path
    except ValueError:
        return False


def fetch_games(api_base: str, timeout: float) -> list[dict]:
    """
    从站内公开接口分页读取全部游戏。
    请求参数：api_base —— 后端 API 根地址（包含 /api）；timeout —— 单次请求超时秒数，正数
    返回参数：按接口顺序合并后的游戏字典列表；接口返回异常时抛出 RuntimeError
    """
    games: list[dict] = []
    page = 1
    while True:
        url = f"{api_base.rstrip('/')}/games?keyword=&page={page}&size=100"
        request = Request(url, headers={"Accept": "application/json", "User-Agent": USER_AGENT})
        with urlopen(request, timeout=timeout) as response:
            payload = json.load(response)
        if payload.get("code") != 0:
            raise RuntimeError(f"游戏列表接口返回异常 code={payload.get('code')}")
        data = payload.get("data") or {}
        items = data.get("list") or data.get("items") or []
        total = int(data.get("total") or 0)
        games.extend(items)
        if not items or len(games) >= total:
            break
        page += 1
        if page > 100:
            raise RuntimeError("游戏列表分页超过 100 页，停止同步")
    return games


def download_image(url: str, timeout: float) -> bytes:
    """
    下载单张封面并限制来源、类型与大小。
    请求参数：url —— 已通过校验的 Steam 封面地址；timeout —— 下载超时秒数，正数
    返回参数：图片原始字节；来源、状态或大小异常时抛出 RuntimeError 或 ValueError
    """
    request = Request(
        url,
        headers={"User-Agent": USER_AGENT, "Accept": "image/avif,image/webp,image/apng,image/*,*/*;q=0.8"},
    )
    with urlopen(request, timeout=timeout) as response:
        if not is_steam_cdn_url(response.geturl()):
            raise ValueError("下载被重定向到非 Steam 图床地址")
        content_type = response.headers.get_content_type()
        if not content_type.startswith("image/"):
            raise ValueError(f"响应类型不是图片：{content_type}")
        data = response.read(MAX_IMAGE_BYTES + 1)
    if not data:
        raise ValueError("图片响应为空")
    if len(data) > MAX_IMAGE_BYTES:
        raise ValueError(f"图片超过 {MAX_IMAGE_BYTES} 字节上限")
    return data


def encode_variants(image_bytes: bytes, appid: int, out_dir: Path) -> list[Path]:
    """
    把源图转成 192 / 360 / 460 宽的三档 WebP，原子写入输出目录。
    请求参数：image_bytes —— 源图字节；appid —— Steam AppID，正整数；out_dir —— 输出目录，不存在时自动创建
    返回参数：按宽度升序排列的三个最终文件路径；编码失败时抛出异常并清理临时文件
    """
    out_dir.mkdir(parents=True, exist_ok=True)
    with Image.open(io.BytesIO(image_bytes)) as source:
        source.load()
        if source.width <= 0 or source.height <= 0 or source.width * source.height > MAX_IMAGE_PIXELS:
            raise ValueError("源图尺寸非法或超过像素上限")
        image = ImageOps.exif_transpose(source).convert("RGB")

    temp_paths: list[Path] = []
    final_paths: list[Path] = []
    try:
        for width in COVER_WIDTHS:
            target_width = min(width, image.width)
            target_height = max(1, round(image.height * target_width / image.width))
            resized = image.resize((target_width, target_height), Image.Resampling.LANCZOS)
            final_path = out_dir / f"{int(appid)}-{width}.webp"
            temp_path = out_dir / f".{int(appid)}-{width}.{os.getpid()}.tmp"
            resized.save(temp_path, format="WEBP", quality=QUALITY_BY_WIDTH[width], method=4)
            os.chmod(temp_path, 0o644)
            temp_paths.append(temp_path)
            final_paths.append(final_path)
        for temp_path, final_path in zip(temp_paths, final_paths):
            os.replace(temp_path, final_path)
    except Exception:
        for temp_path in temp_paths:
            try:
                temp_path.unlink()
            except FileNotFoundError:
                pass
        raise
    return final_paths


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    """
    解析封面同步命令行参数。
    请求参数：argv —— 可选参数列表，None 时读取进程启动参数
    返回参数：包含 api_base、out、timeout、force 的 Namespace
    """
    parser = argparse.ArgumentParser(description="同步 Steam 游戏封面到本地 WebP 目录")
    parser.add_argument("--api-base", default="http://127.0.0.1/api", help="站内 API 根地址")
    parser.add_argument(
        "--out",
        default="/var/www/steam-game-hub/images/covers",
        help="本地封面输出目录",
    )
    parser.add_argument("--timeout", type=float, default=15.0, help="单次网络请求超时秒数")
    parser.add_argument("--force", action="store_true", help="已有三档文件时仍重新下载并转码")
    return parser.parse_args(argv)


def sync_covers(api_base: str, out_dir: Path, timeout: float = 15.0, force: bool = False) -> int:
    """
    同步所有可本地化的游戏封面，单张失败不影响其它游戏。
    请求参数：api_base —— API 根地址；out_dir —— 输出目录；timeout —— 网络超时秒数；force —— 是否强制覆盖已有结果
    返回参数：进程退出码，全部成功或跳过时为 0，存在失败游戏时为 1
    """
    games = fetch_games(api_base, timeout)
    out_dir.mkdir(parents=True, exist_ok=True)
    updated = 0
    skipped = 0
    failed = 0
    for game in games:
        appid = game.get("steamAppid")
        cover_url = game.get("coverUrl")
        if not is_localizable_steam_cover(cover_url, appid):
            skipped += 1
            continue
        expected = [out_dir / f"{int(appid)}-{width}.webp" for width in COVER_WIDTHS]
        if not force and all(path.is_file() for path in expected):
            skipped += 1
            continue
        try:
            image_bytes = download_image(str(cover_url), timeout)
            encode_variants(image_bytes, int(appid), out_dir)
            updated += 1
            if updated % 25 == 0:
                print(f"[covers] 已更新 {updated} 款游戏的封面", flush=True)
        except Exception as exc:  # 单张封面异常只记录并继续，留待下次定时同步重试
            failed += 1
            print(f"[covers] appid={appid} 同步失败：{exc}", file=sys.stderr)
    print(f"[covers] 完成：更新 {updated}，跳过 {skipped}，失败 {failed}，目录 {out_dir}", flush=True)
    return 1 if failed else 0


def main(argv: list[str] | None = None) -> int:
    """
    脚本入口：解析参数并执行一次封面同步。
    请求参数：argv —— 可选参数列表，None 时读取进程启动参数
    返回参数：进程退出码，0 表示成功，1 表示存在失败项
    """
    args = parse_args(argv)
    if args.timeout <= 0:
        raise SystemExit("--timeout 必须大于 0")
    return sync_covers(args.api_base, Path(args.out), args.timeout, args.force)


if __name__ == "__main__":
    raise SystemExit(main())
