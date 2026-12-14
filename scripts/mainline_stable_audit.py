from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
errors = []


def read(path: str) -> str:
    p = ROOT / path
    if not p.is_file():
        errors.append(f"missing required file: {path}")
        return ""
    return p.read_text(encoding="utf-8")


build = read("app/build.gradle")
root_build = read("build.gradle")
build_info = read("app/src/main/java/com/wethaq/app/BuildInfo.java")
video_call = read("app/src/main/java/com/wethaq/app/VideoCallActivity.java")
main = read("app/src/main/java/com/wethaq/app/MainActivity.java")
message_service = read("app/src/main/java/com/wethaq/app/WethaqMessageService.java")
config = read("app/src/main/java/com/wethaq/app/WethaqConfig.java")
server = read("backend/server.js")
backend_package = read("backend/package.json")
workflow = read(".github/workflows/finalize-v2.yml")
ui = read("app/src/main/java/com/wethaq/app/WethaqUi.java")
app_lifecycle = read("app/src/main/java/com/wethaq/app/WethaqApp.java")
admin = read("app/src/main/java/com/wethaq/app/AdminAccessActivity.java")
public_admin = read("app/src/main/java/com/wethaq/app/PublicAdministrationActivity.java")
manifest = read("app/src/main/AndroidManifest.xml")
payment_ui = read("app/src/main/java/com/wethaq/app/ShamCashPaymentActivity.java")
payment_runtime = read("backend/production-injection.mjsinc")

if "id 'com.android.application' version '8.9.1' apply false" not in root_build:
    errors.append("Android Gradle Plugin 8.9.1 is required for API 36")

for needle, message in [
    ("applicationId 'com.wethaq.app'", "applicationId changed or missing"),
    ("compileSdk 36", "compileSdk 36 is missing"),
    ("targetSdk 36", "targetSdk 36 is missing"),
    ("signingConfig signingConfigs.release", "production release must use the release signing config"),
    ("signingConfig signingConfigs.debug", "CI build must use the debug signing config"),
    ("ci {", "dedicated CI build type is missing"),
    ("WETHAQ_KEYSTORE_PATH", "environment-driven production signing path missing"),
    ("WETHAQ_KEYSTORE_PASSWORD", "keystore password must be environment-driven"),
    ("WETHAQ_KEY_ALIAS", "key alias must be environment-driven"),
    ("WETHAQ_KEY_PASSWORD", "key password must be environment-driven"),
]:
    if needle not in build:
        errors.append(message)

version_name_line = next((line for line in build.splitlines() if "versionName" in line), "")
version_code_line = next((line for line in build.splitlines() if "versionCode" in line), "")
gradle_version = version_name_line.split("'")[1] if version_name_line.count("'") >= 2 else ""
build_info_version = build_info.split('VERSION = "')[1].split('"')[0] if 'VERSION = "' in build_info else ""
if not gradle_version or not build_info_version or gradle_version != build_info_version:
    errors.append("Gradle versionName must match BuildInfo.VERSION")
try:
    if int(version_code_line.split()[-1]) < 1:
        errors.append("versionCode must be a positive integer")
except (ValueError, IndexError):
    errors.append("versionCode is missing or invalid")

if "if(!cleaned&&!callEstablished)" not in video_call:
    errors.append("call setup timeout must remain active until ICE reports an established call")
if "if(!cleaned&&!remoteDescriptionSet)" in video_call:
    errors.append("call setup timeout must not stop merely after receiving a remote description")

if '"ws": "8.23.2"' not in backend_package:
    errors.append("WebSocket dependency must remain pinned to patched ws 8.23.2")
if "function receiver(to,res,requesterId=0)" not in server or "self_target_not_allowed" not in server:
    errors.append("backend must reject self-directed operations with an explicit response")
if "receiver(to,res,req.user.sub)" not in server:
    errors.append("backend receiver helper must validate requester identity")
if '.header("Authorization","Bearer "+token)' not in message_service or "request.headers?.authorization" not in server:
    errors.append("Android WebSocket authentication must use the Authorization header")
if "maxPayload:64*1024,perMessageDeflate:false" not in server:
    errors.append("WebSocket server must disable compression and cap inbound frames at 64 KiB")
if "payload.length>65536" not in server or "too_many_signals" not in server:
    errors.append("call signaling must enforce payload and rate limits")

if re.search(r"storePassword\s+['\"]|keyPassword\s+['\"]|-----BEGIN (RSA|EC|PRIVATE) KEY-----", build):
    errors.append("hardcoded production signing credential material detected in Gradle configuration")

source_text = "\n".join([main, server, read("backend/security-smoke-test.mjs")])
if re.search(r"READ_MEDIA_IMAGES", read("app/src/main/AndroidManifest.xml")):
    errors.append("READ_MEDIA_IMAGES must remain removed; use the system photo picker") 
if "ACTION_PICK_IMAGES" not in main:
    errors.append("system photo picker integration missing") 

# Visual identity invariants: these prevent a drift back to parallel UI systems.
for needle, message in [
    ("public static void apply(Activity a)", "WethaqUi global entry point drifted"),
    ("public static View liveHero(Activity a,String headline,String subtitle)", "live visual hero is missing"),
    ('root.setBackgroundResource(R.drawable.bg_wethaq)', "AdminAccess root is outside the shared Wethaq background"),
]:
    haystack = ui + admin
    if needle not in haystack:
        errors.append(message)

for needle, message in [
    ("root.setBackgroundResource(R.drawable.bg_wethaq)", "PublicAdministration root is outside the shared Wethaq background"),
    ('WethaqUi.liveHero(this,"الإدارة العامة في وَثاق"', "PublicAdministration lost the live identity hero"),
]:
    if needle not in public_admin:
        errors.append(message)

if "setBackgroundColor(Color.BLACK)" in admin + public_admin:
    errors.append("hard black activity roots reintroduce a parallel visual system")

if "PremiumActivity" in manifest:
    errors.append("unreferenced PremiumActivity must not remain in the application manifest")

if "root.post(()->WethaqUi.apply(this));" not in main:
    errors.append("MainActivity rebuilt screens must re-apply the shared visual system")

if "WethaqUi.apply(a)" not in app_lifecycle:
    errors.append("Application lifecycle must apply the shared visual system")

if "onViewDetachedFromWindow" not in ui or "handler.removeCallbacks(cycle[0])" not in ui:
    errors.append("live visual gallery must stop its lifecycle callbacks when detached")

for hero in ("wethaq_hero_trust", "wethaq_hero_network", "wethaq_hero_secure"):
    if f"R.drawable.{hero}" not in ui:
        errors.append(f"missing local Wethaq hero asset: {hero}")

if "images.unsplash.com" in ui:
    errors.append("live visual gallery must not depend on external image hosts")

if "unread_" not in main or "unread_count" not in main:
    errors.append("contacts must expose server-authoritative unread-message state")

# Notification channel invariant: message notifications use a stable default channel
# and versioned IDs for explicit custom tones, without deleting channels owned by Android users.
if 'MESSAGE_CHANNEL="wethaq_messages_v2_default"' not in main:
    errors.append("MainActivity must define the stable default message channel")
if 'MESSAGE_CHANNEL_PREFIX="wethaq_messages_v3_"' not in main:
    errors.append("MainActivity must define versioned custom message channels")
if 'MESSAGE_CHANNEL="wethaq_messages_v2_default"' not in message_service:
    errors.append("WethaqMessageService must use the same stable default message channel")
if 'MESSAGE_CHANNEL_PREFIX="wethaq_messages_v3_"' not in message_service:
    errors.append("WethaqMessageService must use the same custom message channel prefix")
if 'new NotificationChannel("wethaq_messages"' in main or 'deleteNotificationChannel("wethaq_messages")' in main:
    errors.append("legacy message channel must never be deleted or recreated by the app")
if "NotificationChannel(id," not in main or 'prefs.edit().putString("message_channel_id",id)' not in main:
    errors.append("MainActivity must create/store the current message channel ID")
if "messageChannel()" not in message_service:
    errors.append("WethaqMessageService must resolve the current message channel dynamically")
if "reconnectDelayMs" not in message_service or "reconnectHandler.removeCallbacks" not in message_service:
    errors.append("message service reconnect must use bounded exponential backoff")


if "setOnLongClickListener" not in main or "/api/contacts/" not in main:
    errors.append("contacts must support long-press deletion")

if "pickSound(801)" not in main or "pickSound(802)" not in main:
    errors.append("settings must expose ringtone and message-tone pickers")

if "app.delete('/api/contacts/:wethaqId'" not in read("backend/production-injection.mjsinc"):
    errors.append("backend contact deletion endpoint missing")
if "identity-name:" not in server or "login-name:" not in server:
    errors.append("identity and login brute-force rate limiting missing")
if "complaint:" not in server or "invalid_complaint" not in server:
    errors.append("complaint rate/size limiting missing")

if re.search(r"-----BEGIN (RSA|EC|OPENSSH|PRIVATE) KEY-----", source_text):
    errors.append("private-key material detected in runtime source")
if re.search(r"(?:storePassword|keyPassword)\s+['\"][^'\"]+['\"]", source_text):
    errors.append("hardcoded signing password detected in runtime source")

if "ShamCashPaymentActivity" not in manifest or "ShamCashPaymentActivity" not in payment_ui:
    errors.append("Sham Cash payment activity or manifest declaration missing")
if "/api/payments/shamcash/orders/:id/submit" not in payment_runtime or "/api/admin/shamcash/orders/:id/decision" not in payment_runtime:
    errors.append("Sham Cash user submission or founder decision route missing")
if re.search(r"WETHAQ_SHAM_CASH_ADDRESS\s*[:=]\s*['\"][a-fA-F0-9]{32}['\"]", server + payment_runtime):
    errors.append("Sham Cash receiver address must be supplied through server environment, never source literals")
if "https://wethaq-backend-production.up.railway.app" not in config:
    errors.append("expected HTTPS Wethaq backend endpoint missing from WethaqConfig")
if 'matches("[A-Za-z0-9_]{3,120}")' not in ui:
    errors.append("shared avatar loader must reject malformed Wethaq IDs")
if "open" + "relayproject" in main:
    errors.append("public demo TURN credentials must not remain in Android source")
if "/api/calls/ice-config" not in server:
    errors.append("server-side ICE configuration endpoint missing")
if re.search(r"http://(?!127\.0\.0\.1(?::\d+)?(?:[\"/]|$))", main):
    errors.append("non-local cleartext HTTP endpoint detected in Android source")

for needle, message in [
    ("function auth(", "backend authentication middleware missing"),
    ("jwt.verify(", "JWT verification missing"),
    ("foreign_keys=ON", "SQLite foreign-key enforcement missing"),
    ("journal_mode=WAL", "SQLite WAL mode missing"),
    ("express.json({limit:'12mb'})", "bounded JSON request size missing"),
    ("function rateLimit(", "rate limiting missing"),
]:
    if needle not in server:
        errors.append(message)

for needle, message in [
    ("actions/checkout@v5", "checkout action pin missing"),
    ("actions/setup-java@v5", "Java setup pin missing"),
    ("java-version: '17'", "Java 17 pin missing"),
    ("actions/setup-node@v5", "Node setup pin missing"),
    ("node-version: '22.23.2'", "Node 22.23.2 pin missing"),
    ("gradle/actions/setup-gradle@v5", "Gradle setup action pin missing"),
    ("gradle-version: '8.11.1'", "Gradle 8.11.1 pin missing"),
    ("lintCi", "CI lint gate missing"),
    ("actions/upload-artifact@v6", "artifact publication action v6 missing"),
    ("assembleCi", "CI assemble gate missing"),
    ("bundleCi", "CI AAB build gate missing"),
    ("assembleRelease", "production APK build gate missing"),
    ("bundleRelease", "production AAB build gate missing"),
    ("apksigner", "APK signature verification gate missing"),
    ("--print-certs", "certificate inspection gate missing"),
    ("actions/upload-artifact@v6", "artifact publication gate missing"),
    ("npm run security:audit", "backend dependency security audit gate missing"),
]:
    if needle not in workflow:
        errors.append(message)

if "permissions:\n  contents: read" not in workflow:
    errors.append("workflow-wide GitHub token permission must be read-only")
production_section = workflow.split("  production:", 1)[1] if "  production:" in workflow else ""
if "permissions:\n      contents: write" not in production_section:
    errors.append("only the production job may receive contents: write permission")

if re.search(r"secrets\.WETHAQ_(PRODUCTION_KEYSTORE_B64|KEYSTORE_PASSWORD|KEY_ALIAS|KEY_PASSWORD|CERT_SHA256)", workflow):
    # These secrets belong only to the protected production job. Ensure the
    # non-production validation job remains secret-free by checking its scope.
    validation = workflow.split("  production:", 1)[0]
    if "secrets." in validation:
        errors.append("production secrets leaked into the validation job")

for p in ROOT.rglob("*"):
    if not p.is_file() or ".git" in p.parts:
        continue
    if p.name.lower() in {"secrets.txt", ".env", ".env.production", "wethaq-production.jks", "wethaq-production.keystore"}:
        errors.append(f"secret-bearing file must not be committed: {p.relative_to(ROOT)}")

if errors:
    print("MAINLINE_STABLE_AUDIT_FAIL")
    for error in errors:
        print(f"- {error}")
    sys.exit(1)

print("MAINLINE_STABLE_AUDIT_OK")
