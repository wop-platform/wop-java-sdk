#!/usr/bin/env python3
"""发布 tag 守卫：判定 tag 是否允许发布到 Maven Central。

用法: python3 scripts/release-tag-guard.py <tag>
退出码:
  0 = 允许发布（正式发行版本）
  1 = 跳过（预发布或白名单外后缀，fail-closed）
  2 = 用法错误

口径（白名单，fail-closed）：
  允许发布:
    v?X.Y.Z                纯数字正式版本
    v?X.Y.Z-jdk15on.N      jdk15on 兼容发行线（必须带 .N 序号）
  一律跳过:
    Maven 预发布限定词（alpha/beta/milestone/rc/cr/snapshot、M1 等）、
    无序号 -jdk15on、以及白名单外的任何后缀。
  未知后缀 fail-closed 的理由：Maven Central 发布不可撤回，宁可跳过等人工确认；
  新增发行线时在此处显式加入白名单并补测试。
"""
import re
import sys

VERSION_PREFIX = "v"

RELEASE_PATTERNS = (
    re.compile(r"\d+(?:\.\d+)*"),
    re.compile(r"\d+(?:\.\d+)*-jdk15on\.\d+"),
)


def strip_v_prefix(tag: str) -> str:
    return tag[len(VERSION_PREFIX):] if tag.startswith(VERSION_PREFIX) else tag


def is_publishable(tag: str) -> bool:
    version = strip_v_prefix(tag)
    return any(p.fullmatch(version) for p in RELEASE_PATTERNS)


def main(argv) -> int:
    if len(argv) != 1 or not argv[0] or argv[0] != argv[0].strip():
        print("usage: release-tag-guard.py <tag>", file=sys.stderr)
        return 2
    tag = argv[0]
    if is_publishable(tag):
        print(f"publish\t{tag}\t正式发行版本")
        return 0
    print(f"skip\t{tag}\t预发布或白名单外后缀（不发布 Maven Central）")
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
