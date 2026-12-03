#!/usr/bin/env python3
"""Prepare Mac App Store signing for the Safari extension on a GitHub macOS runner. Runs only in CI (safari-extension.yml).

What it does, with the App Store Connect API key (the same key the iOS TestFlight job uses):
  1. finds the two bundle ids (app + extension);
  2. finds the Mac Installer Distribution certificate and writes it next to the private key from MAC_INSTALLER_KEY_BASE64 as a .p12;
  3. finds the Apple Distribution certificate that matches the .p12 in DIST_CERT_P12_BASE64;
  4. (re)creates one MAC_APP_STORE provisioning profile per bundle id and installs it;
  5. writes the profile names / uuids to $GITHUB_ENV.

It never prints a key, a password or certificate content. Failure messages are the HTTP status and Apple's error title only.
"""
import base64, json, os, plistlib, subprocess, sys, tempfile, time, urllib.error, urllib.parse, urllib.request

API = "https://api.appstoreconnect.apple.com"
APP_ID = os.environ.get("SAFARI_APP_BUNDLE_ID", "com.tappyai.TappyAI")
EXT_ID = APP_ID + ".Extension"


def die(msg):
    print(f"::error::{msg}")
    sys.exit(1)


def token():
    import jwt  # pip install pyjwt cryptography (done by the workflow)
    key = open(os.environ["ASC_KEY_PATH"]).read()
    now = int(time.time())
    return jwt.encode({"iss": os.environ["ASC_ISSUER_ID"], "iat": now, "exp": now + 900, "aud": "appstoreconnect-v1"},
                      key, algorithm="ES256", headers={"kid": os.environ["ASC_KEY_ID"], "typ": "JWT"})


def call(method, path, body=None, query=None):
    url = API + path + ("?" + urllib.parse.urlencode(query) if query else "")
    req = urllib.request.Request(url, method=method, data=json.dumps(body).encode() if body else None,
                                 headers={"Authorization": "Bearer " + token(), "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            raw = r.read()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        try:
            errs = [x.get("title", "?") + ": " + x.get("detail", "") for x in json.loads(e.read()).get("errors", [])]
        except Exception:
            errs = []
        die(f"{method} {path} -> HTTP {e.code} {'; '.join(errs)[:400]}")


def sh(*a, **k):
    return subprocess.run(a, check=True, capture_output=True, **k)


def cert_der_of_p12(p12_path, password):
    pem = b""
    for extra in ([], ["-legacy"]):  # LibreSSL (macOS) takes no -legacy; OpenSSL 3 needs it for old p12 files
        r = subprocess.run(["openssl", "pkcs12", "-in", p12_path, "-nokeys", "-passin", "pass:" + password, *extra], capture_output=True)
        if r.returncode == 0 and b"BEGIN CERTIFICATE" in r.stdout:
            pem = r.stdout
            break
    der =subprocess.run(["openssl", "x509", "-outform", "der"], input=pem, capture_output=True, check=True).stdout
    return base64.b64encode(der).decode()


def main():
    work = os.environ["RUNNER_TEMP"]
    out = {}

    # --- bundle ids
    ids = {}
    for ident in (APP_ID, EXT_ID):
        r = call("GET", "/v1/bundleIds", query={"filter[identifier]": ident, "filter[platform]": "MAC_OS,UNIVERSAL,IOS", "limit": 50})
        hit = [d for d in r["data"] if d["attributes"]["identifier"] == ident]
        if not hit:
            die(f"bundle id {ident} is not registered on the Apple Developer account")
        ids[ident] = hit[0]["id"]
    print("bundle ids found:", len(ids))

    # --- installer certificate -> p12 with the private key we generated
    certs = call("GET", "/v1/certificates", query={"filter[certificateType]": "MAC_INSTALLER_DISTRIBUTION", "limit": 50})["data"]
    if not certs:
        die("no Mac Installer Distribution certificate on the account")
    inst = certs[-1]
    cer = os.path.join(work, "installer.cer")
    open(cer, "wb").write(base64.b64decode(inst["attributes"]["certificateContent"]))
    key = os.path.join(work, "installer.key")
    open(key, "wb").write(base64.b64decode(os.environ["MAC_INSTALLER_KEY_BASE64"]))
    pem = os.path.join(work, "installer.pem")
    sh("openssl", "x509", "-inform", "der", "-in", cer, "-out", pem)
    pw = base64.b16encode(os.urandom(12)).decode()
    inst_p12 = os.path.join(work, "installer.p12")
    # macOS `security import` cannot read the AES-based p12 that OpenSSL 3 writes by default; ask for the old 3DES/SHA1 form.
    try:
        sh("openssl", "pkcs12", "-export", "-inkey", key, "-in", pem, "-out", inst_p12, "-passout", "pass:" + pw,
           "-certpbe", "PBE-SHA1-3DES", "-keypbe", "PBE-SHA1-3DES", "-macalg", "sha1")
    except subprocess.CalledProcessError:  # LibreSSL already writes the old form and rejects these flags
        sh("openssl", "pkcs12", "-export", "-inkey", key, "-in", pem, "-out", inst_p12, "-passout", "pass:" + pw)
    print(f"::add-mask::{pw}")
    out["INSTALLER_P12"] = inst_p12
    out["INSTALLER_P12_PASSWORD"] = pw
    print("installer certificate:", inst["attributes"].get("name"), "expires", inst["attributes"].get("expirationDate"))

    # --- the Apple Distribution certificate that matches our .p12 secret
    dist_p12 = os.path.join(work, "dist.p12")
    open(dist_p12, "wb").write(base64.b64decode(os.environ["DIST_CERT_P12_BASE64"]))
    out["DIST_P12"] = dist_p12
    dist_pw = os.environ["DIST_CERT_P12_PASSWORD"]
    mine = None
    try:
        mine = cert_der_of_p12(dist_p12, dist_pw)
    except Exception:
        mine = None
    all_dist = call("GET", "/v1/certificates", query={"filter[certificateType]": "DISTRIBUTION", "limit": 50})["data"]
    match = [c for c in all_dist if mine and c["attributes"]["certificateContent"] == mine]
    if not match:
        die(f"none of the {len(all_dist)} Apple Distribution certificates on the account matches DIST_CERT_P12_BASE64")
    dist = match[0]
    print("apple distribution certificate matched:", dist["attributes"].get("name"))

    # --- provisioning profiles (recreate, so the profile always lists the current certificate)
    pdir = os.path.expanduser("~/Library/MobileDevice/Provisioning Profiles")
    os.makedirs(pdir, exist_ok=True)
    existing = call("GET", "/v1/profiles", query={"filter[profileType]": "MAC_APP_STORE", "limit": 200})["data"]
    for ident, bid in ids.items():
        name = "TappyAI Safari " + ("app" if ident == APP_ID else "extension") + " (MAC_APP_STORE)"
        for p in existing:
            if p["attributes"]["name"] == name:
                call("DELETE", "/v1/profiles/" + p["id"])
        body = {"data": {"type": "profiles", "attributes": {"name": name, "profileType": "MAC_APP_STORE"},
                         "relationships": {"bundleId": {"data": {"type": "bundleIds", "id": bid}},
                                           "certificates": {"data": [{"type": "certificates", "id": dist["id"]}]}}}}
        prof = call("POST", "/v1/profiles", body)["data"]["attributes"]
        raw = base64.b64decode(prof["profileContent"])
        uuid = prof["uuid"]
        open(os.path.join(pdir, uuid + ".provisionprofile"), "wb").write(raw)
        key_name = "APP" if ident == APP_ID else "EXT"
        out[f"PROFILE_{key_name}_NAME"] = name
        out[f"PROFILE_{key_name}_UUID"] = uuid
        print("profile installed:", name)

    with open(os.environ["GITHUB_ENV"], "a") as f:
        for k, v in out.items():
            f.write(f"{k}={v}\n")


if __name__ == "__main__":
    main()
