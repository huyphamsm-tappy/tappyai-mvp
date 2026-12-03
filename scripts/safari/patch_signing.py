#!/usr/bin/env python3
"""Set MANUAL signing per target in the Xcode project the Safari converter generated (CI only, on a scratch copy).

usage: patch_signing.py <project.pbxproj> <app-bundle-id> <team-id> <app-profile-name> <extension-profile-name>

xcodebuild takes one provisioning profile for a whole run, but the app and its extension need different ones, so the choice is
written into each target's own build settings, picked by the bundle id found in that settings block.
"""
import re, sys

path, app_id, team, app_profile, ext_profile = sys.argv[1:6]
ext_id = app_id + ".Extension"
text = open(path, encoding="utf-8").read()
OWN = re.compile(r"^\t*(CODE_SIGN_STYLE|CODE_SIGN_IDENTITY(\[sdk=[^\]]*\])?|DEVELOPMENT_TEAM|PROVISIONING_PROFILE_SPECIFIER|CODE_SIGN_INJECT_BASE_ENTITLEMENTS)\b.*\n", re.M)
patched = 0


def fix(m):
    global patched
    body = m.group(2)
    b = re.search(r"PRODUCT_BUNDLE_IDENTIFIER = ([^;]+);", body)
    if not b:
        return m.group(0)
    ident = b.group(1).strip().strip('"')
    if ident not in (app_id, ext_id):
        return m.group(0)
    profile = ext_profile if ident == ext_id else app_profile
    body = OWN.sub("", body)
    add = (f'\t\t\t\tCODE_SIGN_STYLE = Manual;\n\t\t\t\tCODE_SIGN_IDENTITY = "Apple Distribution";\n'
           f'\t\t\t\tDEVELOPMENT_TEAM = {team};\n\t\t\t\tPROVISIONING_PROFILE_SPECIFIER = "{profile}";\n')
    patched += 1
    return m.group(1) + body.rstrip("\n") + "\n" + add + m.group(3)


new = re.sub(r"(isa = XCBuildConfiguration;\s*buildSettings = \{\n)(.*?)(\t\t\t\};)", fix, text, flags=re.S)
if patched < 4:  # app + extension, Debug + Release
    sys.exit(f"::error::expected to patch 4 build configurations, patched {patched}")
open(path, "w", encoding="utf-8").write(new)
print("patched build configurations:", patched)
