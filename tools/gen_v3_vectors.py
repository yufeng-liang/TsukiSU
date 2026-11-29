# -*- coding: utf-8 -*-
"""生成 V3 签名的对照向量（合成 blob，不依赖 libauth.so 解密结果）。

用途：给 Kotlin 侧（local/crypto）做单测对照，验证 segment/plain/password/salt/bcrypt 五步与 Python 逐字节一致。

关键发现（写进注释备查）：
  bcrypt 的 salt 为 22 字符 = 132 bit，实际只用前 128 bit，因此实现要求末位字符的低 4 bit 为 0，
  也就是末位字符必须是标准 base64 表中 index % 16 == 0 的四个字符之一：A(0) / Q(16) / g(32) / w(48)。
  V3 的 _shift_last_char(-5) 让末位基本随机，命中合法末位的概率只有 4/64 = 1/16，
  这才是 Python 侧需要「时间戳前探」的原因，与酷安服务端无关（服务端只做 bcrypt 比对）。
  => Kotlin 自实现 EksBlowfish 时不必复刻这个抛错行为，但必须保证在合法末位上结果与 Python 完全一致。
"""
import base64, hashlib, json, sys
import bcrypt

_STD_B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
VERSION_CODE = 2604201
PACKAGE = "com.coolapk.market"


def synthetic_blob():
    out = []
    for i in range(100):
        raw = bytes(((i * 31 + j * 7) % 256) for j in range(96))
        chunk = base64.b64encode(raw).decode("ascii")
        assert len(chunk) == 128 and "=" not in chunk
        out.append(chunk)
    return "".join(out)


def shift_last_char(s, shift):
    idx = _STD_B64.index(s[-1])
    return s[:-1] + _STD_B64[(idx + shift) % 64]


def build(device, ts, blob, version_code=VERSION_CODE, package=PACKAGE):
    idx = ((ts + version_code) % 100) * 4 + 0x80
    chunk = blob[idx:idx + 0x80]
    segment = base64.b64decode(chunk)
    md5_device = hashlib.md5(device.encode("utf-8")).hexdigest().encode("ascii")
    plain = (package.encode("utf-8") + b"&" + segment + b"&" + md5_device + b"&"
             + str(ts).encode("ascii") + b"&" + str(version_code).encode("ascii"))
    pw = hashlib.md5(base64.b64encode(plain)).hexdigest().encode("ascii")
    salt_src = base64.b64encode(f"{ts:x}/{hashlib.md5(plain).hexdigest()}".encode("ascii")).decode("ascii").rstrip("=")
    salt22 = shift_last_char(salt_src[:22], -5)
    return idx, segment, plain, pw, salt22


def vector(device, ts, blob, version_code=VERSION_CODE, package=PACKAGE):
    idx, segment, plain, pw, salt22 = build(device, ts, blob, version_code, package)
    setting = f"$2y$10${salt22}".encode("ascii")
    hashed = bcrypt.hashpw(pw, setting)
    return {
        "device": device,
        "ts": ts,
        "version_code": version_code,
        "package": package,
        "blob_index": idx,
        "segment_b64": base64.b64encode(segment).decode("ascii"),
        "plain_b64": base64.b64encode(plain).decode("ascii"),
        "password_hex": pw.decode("ascii"),
        "salt22": salt22,
        "bcrypt_hash": hashed.decode("ascii"),
        "token": "v3" + base64.b64encode(hashed).decode("ascii").rstrip("="),
    }


def collect(device, base_ts, blob, want=3, window=400):
    got, rejected = [], []
    ts = base_ts
    while len(got) < want and ts < base_ts + window:
        try:
            got.append(vector(device, ts, blob))
        except ValueError as exc:
            rejected.append({"device": device, "ts": ts, "error": str(exc)})
        ts += 1
    return got, rejected


def main():
    blob = synthetic_blob()
    devices = [
        "ShuzlmID; ; ; ; Xiaomi; Redmi; 23127PN0CC; missi-user 15; null",
        "test-device-code-abcdef",
        "",
        base64.b64encode(b"ShuzlmID;;;samsung;SM-S9180;missi").decode().rstrip("=")[::-1],
    ]
    vectors, rejected = [], []
    for dev in devices:
        ok, bad = collect(dev, 1700000000, blob)
        vectors.extend(ok)
        rejected.extend(bad[:2])
    # 固定一组指定时间戳的用例，便于跨语言复查（取已知可成功的 ts）
    pinned = [1700000000 + k for k in range(32)]
    pinned_ok = []
    for ts in pinned:
        try:
            pinned_ok.append(vector(devices[0], ts, blob))
        except ValueError:
            pass
    out = {
        "blob_len": len(blob),
        "blob_sha256": hashlib.sha256(blob.encode()).hexdigest(),
        "blob_head64": blob[:64],
        "bcrypt_lib": getattr(bcrypt, "__version__", "?"),
        "vectors": vectors,
        "pinned_ok_ts": [v["ts"] for v in pinned_ok[:3]],
        "pinned_vectors": pinned_ok[:3],
        "invalid_salt_examples": rejected,
    }
    path = sys.argv[1] if len(sys.argv) > 1 else "v3_vectors.json"
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(out, fh, ensure_ascii=False, indent=2)
    print("wrote", path)
    print("vectors:", len(vectors), "pinned:", len(pinned_ok), "invalid_examples:", len(rejected))
    for v in vectors + pinned_ok[:3]:
        print(v["ts"], v["salt22"][-4:], v["token"][:40])


if __name__ == "__main__":
    main()