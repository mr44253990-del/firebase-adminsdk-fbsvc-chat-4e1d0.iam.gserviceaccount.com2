# Convo Chat 5.0 "Nova" — plan & status (A → Z)

Branch: `feature/nova-2050-mega-update` · version 5.0.0 (code 63) · Worker API 55

Legend: ✅ done in this branch · 🔧 needs a one-time server step by the admin (see bottom) · 📱 needs a check on a real phone

## AM. Version 7.3.0 — auto-pause/scroll fix, boost on, ⋮ sheet, audio empty fix, post cards (2026-12-16)

Worker API 65 (embed page: volume + restart commands). Rakib phone report + screenshot.

- **Auto-pause root causes fixed:** manual AUDIOFOCUS_GAIN fought the embed WebView's own focus; LOSS wrote user-intent isPaused with no GAIN resume (stuck until tap) — manual request removed, ExoPlayer handleAudioFocus=true. Watchdog retries play while active/not user-paused (autoplay block, pre-playing visibility pause, ignored first command). Ended safety-net: auto-scroll off restarts (seek 0 + play bridge command; Dailymotion/TikTok-local never looped). First tap on a stopped reel plays. Pager fling capped at 1 page.
- **Auto-scroll default OFF** (versioned pref key resets stale ON once; toggle now visible in ⋮ sheet + settings). **Loudness boost default ON**, +10dB on the real native audio session (session 0 was a no-op on many phones), embed falls back to output mix; worker page now honours volume command.
- **⋮ menu redesign:** stock dropdown → glass bottom sheet, gradient icon tiles, Engage/Video/Playback/More sections, visible switches (sound/boost/auto-scroll), staggered spring rows.
- **Audio 'Nothing found' root cause:** runCatching swallowed CancellationException — a cancelled older search finished later and emptied newer results while a song played. Cancellation rethrown, generation-guarded writes, progressive/cached results never replaced by fake empty, archive fan-out capped (IO saturation/rate-limit), Retry button, now-playing bar survives list refresh.
- **Post cards dynamic:** liquid-glass container (radius 28, no blur/shadow), smarter typography (19sp title, 15.5sp name), pill action bar 48dp with counts-ready labels, styled-post contrast fixed (summary/divider/actions/music light), skeleton matched.
- 📱 Phone retest: reels never auto-pause/auto-scroll, boost audible, ⋮ sheet, audio search typing fast, post feed scroll/design.

## AL. Version 7.2.0 — Reels redesign, audio cache, call amplitude, notification fix (2026-12-16)

Worker API 64. Rakib reference screenshot + English spec: unified nav, clean reels, no side rail.

- **Reels:** same floating glass capsule on Reels (tab 6, Reels active, dark tint over video), header Search pill/filter/lock/shield/bell/avatar all functional, For You/Following segmented (Following = followed Convo creators, honest empty state), side rail removed, double-tap heart effect only (no like sent/saved), comment/share/save/download in top-right ⋮, creator avatar/name/verified/Follow/caption See more above nav.
- **Pause/sound:** centre tap now toggles (overlay was left-45% so provider paused + auto-resume undid it); embed volume bridge command sets 100% after unmute, audio focus, optional +6dB loudness boost. Provider seek/volume no longer tappable (menu instead).
- **Algorithm:** on-device signals (watch/completion/rewatch/skip/save/share/comment/follow/not-interested), creator+tag affinity 7-day decay, freshness/diversity/no-repeat, frozen session order.
- **Audio:** cache-first (memory+disk JSON, silent background refresh, offline cached, search cache), +Free Music Archive/Musopen/Netlabels keyless CC (ccMixter rejected: mp3 403; Pixabay/Bensound no official audio API), progressive parallel fetch, liquid-glass search/now-playing, flat rows.
- **Call:** real amplitude from WebRTC stats (local media-source + remote inbound-rtp), equalizer ring/waveform/speaking pill/group tile levels, fake sine removed, reduce-motion safe.
- **Notification root causes fixed:** session-restore never re-registered FCM token; 12s blocking presence write before notify; Worker kept dead token forever (now newest copy, dead-token delete+retry+self-heal, TTL); group push wrong channel/generic body; stale open-chat marker. Data-only high-priority kept (app-lock privacy).
- **Chat like:** centre overlay removed, anchored mini-burst at bubble corner (group overlay still old).
- Embed local save still legally excluded — offline bookmark + native download. 📱 Phone retest: nav/header/tabs, centre pause, double-tap, sound, audio cache reopen, call loud/quiet, notification after reinstall, chat like.

## AK. Version 7.1.0 — comment/like fix, top ⋮, download fix, design polish, AI voice (2026-12-15)

Worker API 63. Rakib report: comment box click does nothing, download not working, ⋮ to top, overnight design, AI call if possible.

- **Root cause:** TikTok/YouTube embeds render NO like/comment rail (controls=1 = playback only); v6.9 hiding Convo rail left embeds with no like/comment entry at all. Fix: Convo rail (like+count/comment+count/share, native +download) on every reel; gesture overlay left 45% clear of top/bottom provider zones; local-fallback embed URLs controls 0→1; provider title/logo links open real app/browser (onCreateWindow + main-frame hand-off); thumbnail overlay stops eating touches after grace; react/comment transactional with failure rollback/restore.
- **⋮ top:** one menu top-right below capsule (Save, Download or honest embed reason→Save, Open original, Share/Copy Convo link, Mute, Offline, Search, Not interested, Report); bottom/side ⋮ removed.
- **Download:** pack refill no longer clobbers manual download (merge candidates, APPEND, syncRefill downloading+10min guard, downloadOne no longer enables pack), limit/2GB pre-check honest toast, 60s read timeout, ftyp validation (error pages rejected), failed candidates kept + WorkManager retry/backoff, finished file copied to Gallery Movies/Convo (API 29+). Embed download still legally excluded.
- **Design polish:** labelSmall 12sp; reduce-motion truly stops ambient infinite animations (audio EQ/disc, settings hero, liquid/nova helpers); EQ graphicsLayer scaleY; audio row declutter + 48dp targets; settings hero scrim; drawer duplicate search removed + 48dp CTA/chips; reels rail/capsule 44-48dp + 12sp labels; empty states centred with actions (offline/search/audio).
- **AI voice:** POST /agent/voice (URL or base64 ≤2MiB, magic-byte sniff, SSRF guard, R2 agent-voice/ re-host, 50/day, audit without audio), GET /agent/messages voice fields + since/limit, admin thread live listener + voice bubble + mic voice reply (R2 kind agent-voice), prompt curl examples. Live realtime voice via curl still impossible — voice notes are the closest real path.
- 📱 Phone retest: embed like/comment tap, TikTok controls tap, top ⋮, native download → Gallery, offline pack, agent voice → admin reply → agent poll.

## AJ. Version 7.0.0 — Audio Library (2026-12-15)

- Sources: +Internet Archive (CC-licensed audio, downloads-sorted) +Wikimedia Commons (free audio) keyless; existing Audius/Openverse/Radio Browser full/open, iTunes/Deezer 30s previews, Jamendo/Freesound when admin adds keys in Admin audio panel. Library default ON, iTunes country BD with IN/US fallback (BD storefront returns no songs).
- 🇧🇩 Trending in Bangladesh + mood chips (Romantic/Sad/Happy/Party/Lofi/Islamic/Bangla/Hindi/বাংলা/হিন্দি), BN/Hindi ranking boost in All search, mood query expansion.
- ⭐ Starred tracks (phone-local store, cap 500), Starred tab, star on every row.
- Post composer Add music (existing) + feed playback; Note sound (existing) + @mention suggestions/chips/highlight, note design polish, music badge.
- Licence honesty: no copyrighted Bangla/Hindi full songs; CC/open tracks + 30s previews + radio only, per-source note in UI.
- 📱 Phone retest: each source tab plays, star/unstar, post with music plays in feed, note sound+mention.

## AI. Version 6.9.0 — blur/black admin setting, embed rail hide, auto-scroll, no-approval, 10-day expiry, file progress, scan OCR, call auto-hide (2026-12-15)

Worker API 62. Rakib phone screenshots: landscape TikTok blur fill + TikTok counts behind Convo rail + "More videos" end-screen.

- **Blur/black:** app_config/reels {blurEnabled, expiryDays} realtime listener (ReelsConfig); admin switch in Admin Reels Library; off = black bars. Embed page blur/ar params, landscape box over blurred poster or black; native blurred thumbnail. Aspect stored embedWidth/Height at import (old posts: provider letterbox until re-import).
- **Embed rail hide:** Convo like/comment/share/download rail only on native reels; embed = small ⋮ (Save/Open original/Copy/Share/Mute/Offline/Search/Report). TikTok/YT/Vimeo controls=1, tap overlay left 55% so provider rail/comments clickable. Embed download still legally excluded — Save/bookmark + Open original instead.
- **Auto-scroll** top toggle (persisted), loop off + ended bridge/native STATE_ENDED -> next reel. **Auto-pause fix:** provider paused event no longer sets user pause; unexpected pause auto-resumes; lifecycle resume.
- **No approval:** user/agent link direct publish (drip = speed only, first agent item instant), revive pending/rejected duplicates. **Expiry default 10 days**, admin chips 0/3/7/10/15/30/60, config authoritative for agent/user, prompt/curl updated.
- **Files:** any type, honest 95 MiB cap preflight (storage Worker cap), sender+receiver %/speed/ETA (RTDB throttled, stale-safe), real cancel, download ETA + Retry, server file no longer deleted unless deleteDeliveredMedia. No resumable upload yet.
- **Scan PDF:** pre-send sheet (preview/name/page count/Send/Save/Copy text), all pages kept, ML Kit OCR English/Latin only (Bengali unsupported).
- **Call:** controls auto-hide 3s fade/slide, tap show, red End pill always; group call same.
- 🔧 Admin: publish firestore.rules (additive expiresAfterDays/defaultExpiryDays), cron */15 still needed. 📱 Phone retest: blur toggle both ways, TikTok comment click + pager swipe, auto-scroll, file >95MB/cancel, scan OCR, call hide.

## AH2. Version 6.8.0 — Reels download/like/offline fix (2026-12-15)

Rakib-এর report: কিছু video download হয় না, Like দিলে video পাল্টে যায়,
offline download হয় না। Audit-এ পাওয়া root cause ও fix:

- **Like দিলে video বদলানো:** feed order প্রতিবার posts update-এ (like/comment)
  reshuffle হতো আর seen-filter বর্তমান reel বাদ দিত — pager-এর একই page-এ
  অন্য video চলে আসত। এখন session order frozen; নতুন reel শেষে যোগ হয়।
- **Download:** per-reel Download বাটনই ছিল না (শুধু offline pack)। এখন rail-এ
  Download — native reel সরাসরি download (mobile data-তেও), embed হলে কারণসহ
  toast (TikTok/YouTube নিয়মে download নয়)। isDownloadable-এ r2 reel বাদ
  পড়ত (isReel false হলে) — ঠিক।
- **Offline হয় না:** Wi-Fi only default ON + UNMETERED constraint — mobile
  data-তে নীরবে অপেক্ষা করত, কোনো বার্তা ছিল না। এখন স্পষ্ট বার্তা, fail-এর
  কারণ + Retry বাটন, stale partial (416) নিজে ঠিক করে, offline list আর
  recompose-এ shuffle হয় না।
- 📱 Phone retest: Like দিয়ে দেখা video বদলায় কিনা, native reel Download,
  embed-এ কারণ toast, offline pack mobile data/Wi-Fi দুটোতেই।

## AH. Version 6.7.0 — AI Agent API, screenshot fix, agent call-admin (2026-12-15)

Worker API 61.

- **AI Agent API:** Admin → AI Agent API থেকে TikTok / YouTube / both scope-এর key
  generate (hash-only store, revoke/regenerate, rate limit + daily cap), ready curl +
  copy-ready AI prompt (key বসানো), expiry default 2 মাস (1/2/3/কখনো নয়)।
  Worker: POST /agent/reels (bulk 20, dedupe, oEmbed validate, drip queue),
  GET /agent/status, POST /agent/call-admin (ringing request screen + chat thread),
  POST /agent/message, GET /agent/messages।
- **Audit:** agentAuditLog — আজ/মোট, কোন key, IP, user-agent, provider, সফল/ব্যর্থ;
  admin panel-এ list/detail। IP শুধু admin দেখে।
- **Call-admin সৎ সীমা:** live voice নয় — ring + কারণ, Accept করলে agent chat thread।
- **Screenshot:** root cause ছিল Privacy toggle ON থাকলে chat/call-এ FLAG_SECURE
  (XOS নীরবে fail করে, preview ঝলক দিয়ে save হয় না) + Conversation settings-এ
  ভুয়া hardcoded "On" row। এখন আসল toggle ওখানেই, app-lock PIN screen সবসময়
  protected, group incoming call-এও FLAG_SECURE, app-এ ফিরলে stale flag clear।
- 🔧 Admin step: Firestore rules publish (agentKeys/agentAuditLog/agentCallRequests/
  agentThreads — additive; Worker API rules ছাড়াই চলে, admin UI-র জন্য লাগবে)।
  RTDB rules বদল নেই। Cron `*/15` আগের মতোই দরকার drip/expiry-র জন্য।
- 📱 Phone retest: key generate → prompt copy → curl দিয়ে test post, call-admin ring,
  screenshot Home/chat-এ (toggle off/on), audit-এ IP দেখা।

## AG. Version 6.6.0 — instant/random reels, offline, search, admin expiry (2026-12-15)

Research + agent discussion: docs/RESEARCH-2026-12-15-V66.md. Worker API 60.

- **Instant/random/no-repeat:** posts load হলেই 4 native reel preload;
  feed session-shuffle, unseen আগে, সব দেখা হলে reshuffle; seen history
  ফোনে (prefs JSON — Room migration risk এড়াতে, destructive fallback আছে)।
- **Offline videos:** Settings + Reels menu থেকে page; limit
  50/100/200/400/500, WorkManager background download, Wi-Fi-only, pause,
  2 GB cap, progress/size; offline-এ random play, online-এ seen মুছে
  refill। শুধু native Convo reel — TikTok/YouTube embed download নয়
  (আইনি সীমা, UI-তে বাংলায় লেখা)।
- **Reels search:** মূল search-এ Reels filter + আলাদা search page
  (thumbnail grid, আরও দেখাও), smart ranking, searchKeywords import/upload-এ।
- **Pause fix:** tap = pause/play (native + embed), double-tap = like +
  heart burst; Sound chip সরানো, clean top capsule, ছোট নিচের glass rail,
  TikTok controls=0 (rail লুকানো ফোনে যাচাই বাকি)।
- **Admin:** bulk select/delete link (post+queue), publish expiry
  Never/1/2/3 মাস; expired app-এ লুকানো + landing 404 + Worker cron
  expireReels (Cloudflare */15 trigger লাগবে)।
- **Share:** সব পথে শুধু Convo /reel/ deep link; landing page-এ embed
  player। Rules additive (expiresAfterMonths) — publish guide দেখো।
- 📱 Phone retest: random/no-repeat, offline download/play/refill, search,
  tap pause (TikTok/YouTube/native), rail overlap, share link।

## AF. Version 6.5.3 — server embed page for TikTok/YouTube reels (2026-12-15)

Phone retest of 6.5.2: app fine, but TikTok/YouTube embed reels STILL black.
The local wrapper (loadDataWithBaseURL pretending to be the Worker origin)
did not convince the providers on a real WebView — a data-loaded page has
no real HTTP navigation/origin behind it, whatever base URL it claims.

- **Worker API 59:** new public `GET /embed/reel?provider=&id=&muted=&
  autoplay=&poster=` returns a real HTML server page framing the official
  player (TikTok player/v1, YouTube IFrame API on youtube-nocookie, Vimeo,
  Dailymotion), strict per-provider id validation, poster https-only +
  escaped, per-provider CSP, cache headers, non-black loading/poster,
  Retry/Open-original banner on error. Bridge: page reports
  ready/playing/paused/error/muted via AndroidBridge.onReelEvent(JSON)
  (+ console/parent postMessage); Android sends mute/unmute/play/pause via
  convo-reel-command postMessage. 23 new worker tests (64/65 suite; the 1
  fail is pre-existing on 6.5.2 HEAD too).
- **App:** ReelEmbedWebView now loadUrl()s the Worker page first (real HTTP
  page, real Referer/origin). Strategy chain: server page -> local wrapper
  -> thumbnail card with Retry/Open original + diagnostic line
  (e.g. `tiktok • server:timeout → local:error-153`). Success means a
  bridge ready/playing event, not onPageFinished. Timeouts: server 12 s,
  local 10 s, preload 20 s, 5 s grace after page finish. Sound still
  auto-on by default, mute via bridge command (no reload), neighbour
  pre-warm muted behind thumbnail, swipe unmutes in place.
- 📱 Needs phone retest: TikTok + YouTube reel playing with sound, swipe
  preload, diagnostic card on bad net. TikTok may still block some
  regions/WebViews — then the card (not black) + diagnostic code shows.

## AE. Version 6.5.2 — embed playback fix, sound auto-on, preload (2026-12-15)

Phone report (Infinix X6836): TikTok imported reel = black screen (name/
hashtags/rail fine), YouTube = "configuration" error, Sound-on tap needed.

- **Root cause:** the embed URL was loaded as the WebView's top-level page,
  which sends no HTTP Referer. Since Jul 2025 YouTube blocks such embeds
  with Error 153 "Video player configuration error" (matches Rakib's
  report); TikTok's player stayed black. Also missing: WebChromeClient,
  third-party cookies. oEmbed endpoints themselves verified live by curl.
- **Fix (`ui/ReelEmbedPlayer.kt`, new):** embed runs in an iframe inside a
  wrapper page loaded with base URL https://convo-chat-companion.
  mr4425390.workers.dev/ (real Referer; same value as YouTube `origin`
  param), referrerpolicy strict-origin-when-cross-origin, iframe allow=
  autoplay/encrypted-media/..., WebChromeClient, third-party cookies,
  mixed-content compatibility, hardware layer, Chrome-mobile UA (no "; wv").
  TikTok URL gains embed_from=oembed (as its own oEmbed HTML uses);
  YouTube gains loop/playlist. Only ReelLinks-allowlisted URLs are framed.
- **Never black:** thumbnail + spinner while loading; main-frame error or
  15 s timeout -> thumbnail card with Retry + Open original.
- **Sound auto-on:** native + embed reels start with sound ON by default
  (mediaPlaybackRequiresUserGesture=false, muted=0); mute chip/centre tap
  toggles and the choice is remembered (convo_reels prefs). Preloaded
  neighbour starts muted, unmutes in place via provider postMessage
  (YouTube IFrame command / TikTok player command) without reloading.
- **Preload:** native reels prefetch next 3 files x 3 MB unmetered; on
  mobile data the next 1 x 1.5 MB (was: nothing on metered). Embed reels
  pre-warm the next page's WebView muted behind its thumbnail (max one
  neighbour, HOT 40 memory guard); swipe keeps the buffer.
- 📱 Needs phone retest: TikTok + YouTube embed actually playing with
  sound, swipe preload smoothness, error card on bad net.

## AD. Version 6.5.1 — hotfix: call crash, public posts, clean drawer (2026-12-15)

Phone-tested on Infinix X6836 (Android 13); three reports fixed. Worker API 58.

- **Crash:** call preview swap spring (22dp -> 0dp, damping .82) undershot to
  about -0.24dp and RoundedCornerShape threw "Corner size in Px can't be
  negative". Radius clamped with coerceAtLeast(0.dp) in CallScreen
  SwapVideoContainer (+ size clamp). Whole-codebase audit of animated
  corner/size/alpha/scale: only proven crash site; cheap guards added for
  drawer scrim alpha, onboarding dot width, chat preview fill fraction and
  bottom-nav slot width. Everything else verified safe (tween or margin).
- **Posts not public (root cause):** createPost wrote .set(post); Firestore
  bean mapping strips the is- prefix, so docs carried "private"/"reel" and
  never "isPrivate"/"isReel". The v6.3 feed query whereEqualTo("isPrivate",
  false) matched nothing — every native post/reel was invisible in the feed,
  and "Only me" posts were not actually private. Fix: explicit map write with
  isPrivate/isReel/isAdminReel (+ legacy dual-write), parse fallback to legacy
  names, own-posts listener (all own posts, self-heals legacy docs on open),
  feed fallback query when the composite index is missing, write-failure
  toast, clearer Public/Only-me chip (BN/EN). Worker public post/reel pages
  now also honour legacy "private": true (API 58).
- **Drawer decluttered:** Smart Hub, AI Studio, What's new, Admin analytics,
  Admin control center rows, Sign out row and version footer removed from the
  profile drawer (back to the reference look). AI Studio -> Settings > Smart
  tools; version + Sign out -> Settings > More (visible rows); Smart Hub /
  What's new already in Settings; Admin analytics via Admin center menu;
  Admin center via drawer header shield. No feature lost.

## AC. Version 6.5.0 — Link Reels + drawer + call fixes (2026-12-15)

Research: `docs/RESEARCH-2026-12-15-V65.md` (4-agent audit). Worker API 57.

**Link import:** Admin → Reels & TikTok → Admin Reels Library (was orphaned +
hard-disabled + parser-dropped). YouTube/TikTok/Vimeo/Dailymotion canonicalized
to provider+videoId, deterministic doc id = dedupe, embed URL built client-side
from allowlist (raw embedHtml never stored/rendered), create-only publish so
re-import cannot wipe engagement. Worker: bulk validate/oEmbed, queue +
drip-publish via scheduled(), user submit + admin approve, rate limit.
Client fallback import if old Worker deployed. 🔧 Rakib: update Worker,
enable Cloudflare Cron Trigger `*/15 * * * *`, publish firestore.rules
(order in docs/RULES-PUBLISH-BN.md).

**Reels UI:** embed reels (active page only loads WebView, muted autoplay,
tap for sound), rail like-pop/comment/save/share-with-deep-link/overflow,
creator attribution, submit-link entry + share-to-Convo "Submit to Reels".

**Drawer:** avatar tap opens right slide glass panel (reference look):
Premium gold card, menu rows + Messages unread badge, Dark toggle +
EN/বাংলা, drag-to-close, spring, scrim (no backdrop blur — HOT 40 GPU).
Chat/group top bars unified flat-glass call pill + overflow menu.

**Deep links:** autoVerify App Links + Worker assetlinks.json (release
fingerprint from CI), /reel/ /group/ landing + in-app handling, post
fetch-by-id, singleTop, pair filter, colourful Worker landing pages.
📱 Verify on phone after Worker deploy.

**Call fixes:** PiP-state trap that hid all controls on return (host-scoped
PiP + ON_RESUME reset + always-visible End pill); TextureView renderer so
self-preview corners clip; tap preview swaps big/small; 12 distinct filters
with failure surfacing + screen-share bypass; lock-screen caller privacy.
Full-screen incoming without overlay permission is correct Android
behaviour (USE_FULL_SCREEN_INTENT), unchanged.

**Performance:** splash 1050->450ms, chat-row LIMIT 1 last message,
stopAllSessionListeners on logout/account switch, listener limits,
presence tick 15s, @Immutable models, skeleton loading, glass banner on
feed+chats, login reduce-motion/keyboard pause, metered reels preload skip.
Deferred: directory/presence scoping (device-test round), comments array
scale, Firestore TTL (console).

📱 NOT tested on a real phone yet.

## AB. Version 6.4.0 "Liquid Glass" — design round (2026-12-15)

Research + agent discussion: `docs/DESIGN-2026-12-15.md`. Custom skill saved at
`~/workspace/custom-skills/compose_liquid_glass_design/` (outside repo).

**Unified glass:** `glassmorphic` now derives fill/rim from the active colour
scheme (dynamic colour flows through), lit gradient rim, softer shadow; new
`dynamicLiquidGlass` for the floating layer. No backdrop blur (GPU cost on
mid-range phones). Post cards + comment bubbles moved off glass to solid
`surfaceContainerLow` so scrolling lists stay cheap.

**Bottom nav:** custom smart capsule — spring sliding selected indicator,
unread badge on Chats, haptic on switch, press-scale, 11sp labels, Tab
semantics. Same five slots/tab indices; create stays centred.

**Motion:** reduce-motion now stills create button, brand ring/sheen, glow
edge, tab entrance, logo tile, waveform and premium background drift.
Create button colours come from the scheme instead of hardcoded rainbow.

**Accessibility touched areas:** nav labels 10sp -> 11sp with selected weight,
comment name 11sp -> 12sp, reply-to 9sp -> 11sp, ModernTitle subtitle 12sp,
brand chip 8.5sp -> 10sp, empty states larger type + icon medallion.

📱 NOT visually tested on a real phone yet (Infinix HOT 40 check pending).

## AA. Version 6.3.0 "Locked & Light" — rules hardening + R8 (2026-12-15)

Publish order + rollback: `docs/RULES-PUBLISH-BN.md`. **Rules protect nothing
until the admin publishes them in the Firebase Console.**

**Profile split:** `publicProfiles/{uid}` public mirror (name/avatar/bio/badges/
social lists; no dob/fcmToken/phoneHash/blockedUsers/device/MFA/ban);
`users/{uid}` owner+admin/staff read only. Directory reads the mirror (admin/
staff keep canonical), migration-on-login + admin backfill endpoint/button,
badge fields rule-checked against canonical doc. `phone_index/{hash}` get-only
contact discovery. `fcm_tokens/{uid}` owner-write, no client read.

**Push-by-uid (Worker API 56):** Worker resolves recipient token server-side,
ignores client token when recipientUid present, overrides sender name/avatar
from caller profile, blocked/banned checks, notification-type allowlist.
Admin broadcast by uid. Client away-reply impersonation removed (Worker does
it). Private posts author-only in rules + Worker /post 404; feed queries
isPrivate==false (composite index in firestore.indexes.json) + own-private
listener. Groups listener whereArrayContains; group membership/admin rules;
poll counter step validation; request/notification field validation;
admin email_verified required.

**RTDB:** DM member self-join hole closed, message senderId bound to auth,
edit/delete own only, unread increment-by-1, status validation, call identity
immutable, group-call member removal host-only, signal `from` bound,
groupVoiceRecording rule added (was always denied), reactions cannot be forged.

**R8:** minify + shrinkResources ON. Keep rules: com.example.data.** (Firebase
models), org.webrtc.**, Signature attributes. CI archives mapping.txt (90d).

🔧 Admin steps: update Worker → install v6.3 → run backfill → create posts
index → publish firestore.rules → publish database.rules.json → checklist.
📱 NOT tested on a real phone yet. Old (≤6.2) clients degrade after publish.

## Z. Version 6.2.0 "Smart & Safe" (2026-12-15)

Full research record: `docs/RESEARCH-2026-12-15.md` (3-agent audit: code/design/security).

**Fixed (proven bugs):**
- Listener leaks: users/stories/groups/group-messages/unread/presence/global-config
  listeners are now removed before re-registering and in `onCleared()` — no more
  duplicate listeners stacking on every login/account switch.
- Limits: stories 300, group messages 500, chat history last 1000.
- Scheduled messages survive reboot (boot receiver + reschedule on app start),
  retry with back-off instead of silently vanishing, never send from the wrong
  account, atomic unread increment.
- Real backup/data-extraction rules: credentials, app-lock hash, admin token,
  drafts and the message database no longer go to cloud backup.
- Removed the inaccurate "End-to-end encrypted" claim; removed unused
  MANAGE_OWN_CALLS permission; keystores added to .gitignore.
- Crash fixes: account-switch banner `firstOrNull`, group poll safe-call.

**New:**
- Chat filters: **Pinned** and **Muted** (filter menu + swipe cycle), with
  friendly filter-aware empty states (Bengali + English).
- **Data usage** card in Settings → Smart tools (downloaded/uploaded/total
  since last restart, no permission needed).
- **Home-screen widget** (opens Convo; shows no message content).
- Reduce motion now also stills the liquid-glass background (battery).
- CI publishes the APK to a GitHub Release on main (artifact expires in 30 days).

**Still pending (admin / next round):** publish firestore/database rules and
harden them (profile doc split needed first), passphrase backup, R8 with
device testing, rotate tokens, remove Pages site, verify Supabase RLS.
📱 NOT tested on a real phone yet.


## A. Launch / loading
- ✅ A1. Removed the separate "Securing your session" screen. The 2FA/session check now runs **inside** the animated launch screen (splash → Home, or splash → 2FA).
- ✅ A2. After sign-in the same launch animation is reused (no second design).
- ✅ A3. Launch screen additions: live stage chips (Connect · Secure · Sync), rotating tips, version label, "Securing your session…" status only while it is really running.

## B. Group calls
- ✅ B1. Pressing audio/video call in a group opens the call screen immediately (no more "join from the notification").
- ✅ B2. Live **Join bar** for every member while a call runs (host name, people count, timer). Becomes "Return" when you are inside.
- ✅ B3. Pressing Call while a call is already running joins that call instead of creating a second room.
- ✅ B4. Host hangs up → the call ends for everyone ("The host ended the call"). Others only leave. Host can also "Leave (keep call running)".
- ✅ B5. Add people during the call (group members first, then other contacts) — they are rung immediately.
- ✅ B6. Audio → video switch during a group call (camera permission, renegotiation with glare handling).
- ✅ B7. Room capacity 8 connected people; every group member (up to 60) may join.
- ✅ B8. Stale call pointers are cleaned automatically (abandoned rooms, ended rooms).
- 🔧 B9. "Add people" by non-hosts needs the updated `database.rules.json` (hosts work with the old rules).

## C. Smart group functions
- ✅ C1. AI catch-up (summary of the last 60 messages).
- ✅ C2. Pinned announcement bar.  ✅ C3. Group description.
- ✅ C4. Admins-only posting.  ✅ C5. Slow mode (10 s – 5 min).  ✅ C6. Co-admins.
- ✅ C7. Member stats (members / online / today / most active).  ✅ C8. @everyone and roll call.
- ✅ C9. Group top bar: two compact call buttons + one menu, so the name is readable.
- ✅ C10. Group photos open full screen and keep their shape.

## D. 1-to-1 calls
- ✅ D1. New incoming-call layout: Decline · Message · Answer on a three-slot grid, swipe track above Answer.
- ✅ D2. Loudspeaker no longer freezes animations (audio routing moved off the main thread).
- ✅ D3. Audio → video switch in the middle of a call.
- ✅ D4. 12 new camera looks (20 total).
- ✅ D5. Light for the front camera: front LED when the phone has one, otherwise a "screen flash" frame + full brightness.
- ✅ D6. Floating call bubble on top of other apps for audio calls (drag, mute, end, tap to return).
- ✅ D7. Status-bar call bar/chip with timer (ongoing-call notification style, Android 12+).

## E. Accounts
- ✅ E1. Several accounts on one phone: pushes carry the intended account; a call/message for another saved account shows a "Switch account" notification; tapping signs in and opens the chat / ringing call.
- ✅ E2. Pushes for accounts that are no longer saved on the phone are ignored.
- ✅ E3. Sign-in screen: constellation background, greeting, typewriter line, feature carousel, tablet width.

## F. Navigation fixes
- ✅ F1. Profile links (`…/profile?uid=` and `convochat://profile`) open the profile (they used to be dropped while the app was still starting).
- ✅ F2. Tapping a message notification opens that chat; group-message notifications open the group; other types open Activity.
- ✅ F3. Post links and QR pairing links wait for the app to be ready as well.

## G. Chats
- ✅ G1. Photos keep their real aspect ratio in bubbles.
- ✅ G2. Chat top bar: only call buttons + menu (search, theme, settings moved into the menu).

## H. AI
- ✅ H1. AI chat keyboard gap fixed (window resize mode + single inset).
- ✅ H2. Database tools: profile search and community facts are fetched from the app database and given to the model; profile cards under the answer.
- ✅ H3. New page: **AI Studio** (rewrite, translate, reply ideas, captions, summary, grammar, bio, ideas, explain).
- ✅ H4. New page: **What's new**.

## I. Admin
- ✅ I1. **Admin AI Copilot**: natural-language commands (Bangla/English) → whitelisted actions: maintenance (with timer), 20 feature switches, notice, broadcast push, ban/unban, Premium grant/remove, profile lookup with e-mail, live report. Works without an AI key for common phrases; the model is used for free-form requests.
- ✅ I2. User management shows sign-in e-mails (+ verified state, provider, last login) — admin only.
- ✅ I3. Smart search: every word must match across name/e-mail/@user/UID/device/bio, operators (`is:new`, `is:inactive`, `is:staff`, `is:unverified`, `is:google`, `is:2fa`, `no:photo`, `v:5.0`, `@gmail.com`), ranking, "find this e-mail in all accounts".
- 🔧 I4. E-mails need the new Worker route `/admin/users/lookup` (Worker API 55).

## J. Notifications
- ✅ J1. Activity box redesigned: animated header with counters and a daily insight, filter chips with counts, time groups, colour-coded cards, unread dots, staggered entrance.

## M. Version 5.1 "Smart" additions
- ✅ M1. **Smart Hub** page: universal search (people, groups, posts, features), shortcuts, online friends.
- ✅ M2. **Group polls** with live results (readable as plain text on older app versions).
- ✅ M3. AI writing tools in group chats.
- ✅ M4. Raise hand in group calls.
- ✅ M5. Offline / back-online connection pill on every page.
- ✅ M6. AI Studio: Tone check, Plan maker, Quiz me.
- ✅ M7. Admin Copilot: Undo, command history, sign a user out of every device.

## O. Version 5.2 additions
- ✅ O1. **Permission Center** page after sign-in (and Settings → Permission manager); Home no longer opens permission pop-ups; the start-up call-readiness dialog is gone.
- ✅ O2. **Chat backup**: one file, chats only; no more duplicate files; optional backup folder (Storage Access Framework) that survives uninstall; Settings → Chat backup (status, back up now, restore).
- ✅ O3. Profile pictures swap silently after the new one has been downloaded.
- ✅ O4. Smart typing indicator (+ "typing…" in the chat top bar).
- ✅ O5. Tour: swipe, dots, "Try it now", pointer, new steps (shown once again after this update).
- ✅ O6. Groups home redesign; group list now carries live-call / pinned / admin data.
- ✅ O7. Group profile: rename, change photo, leave group.
- ✅ O8. Posts: share sheet (Facebook, Messenger, WhatsApp, Telegram, X, link, SMS), AI tools, tag anyone.
- ✅ O9. Chat tools sheet redesign + Video, AI write, AI reply.
- ✅ O10. Notes redesign (thought bubbles, moods, time left).
- ✅ O11. Universal file viewer: photos, video, audio, ZIP (PDF and text already existed).
- ✅ O12. Premium page: spotlight, smart plan picker, tools shelf; occasional non-blocking promo (max once per 3 days).
- ✅ O13. Role-aware Home top bar (admin / staff / Premium) with greeting.
- ✅ O14. Settings: "Backup & permissions" group.
- ✅ O15. Web: login tab switching fixed, QR on phones fixed, chat header opens profile info, motion/glass CSS layer. 🔧 Needs the web site to be re-uploaded (`deploy-web-companion.sh`, then Admin → Web app deploy).
- ⏳ Not done in 5.2: story editor tools/filters, a full redesign of the post composer and post cards, voice-message changes, deeper Settings features.

## P. Version 5.3
- ✅ P1. **Keyboard regression fixed**: `KeyboardResizeMode` restored the old mode with `setSoftInputMode(0)`, which Android ignores, so after one visit to the AI chat every screen stayed in resize mode and the chat composer was covered. The mode is now restored through the window attributes with a holder count; chat and group chat handle the keyboard themselves (resize mode + navigation/IME inset on the composer).
- ✅ P2. Realistic, animated reaction faces (tray, Like button, summary).
- ✅ P3. Quick-reaction button: halo, wobble, "Send once" tray.
- ✅ P4. **Audio library** (Audius, iTunes Search, Radio Browser) for posts and photo stories, with mini player.
- ✅ P5. Admin → Audio library page (master switch, catalogues, API configuration, test, preview) + Copilot switch.
- ❌ P6. Web deploy: the Cloudflare token supplied on 13 Nov had already expired (12 Nov 17:59 UTC), so nothing was published. The web changes are in the repo.

## Q. Version 5.4
- ✅ Q1. "Open Web Version" opens the browser; admin-configurable web card (address, title, benefits, on/off, optional Home placement).
- ✅ Q2. Call delivery: push retry with a fresh token (5 s and 12 s) + realtime in-app call signal through `notifications/{uid}`.
- ✅ Q3. Group swipe-to-reply layout bug fixed.
- ✅ Q4. Calmer chat motion (softer entrance, item placement animation, gentler chat transitions).
- ✅ Q5. Floating call bubble uses the in-app card design (Compose in the overlay window) and has an X to hide; in-app card has X too.
- ✅ Q6. Audio: Deezer, Openverse, Jamendo; "All" tab; master switch sets every catalogue.
- ✅ Q7. Assistant tools drawer + AI Studio / Smart Hub buttons.
- ✅ Q8. Web published to Cloudflare Pages (`convo-chat-companion.pages.dev`, site v5.2.0).

## S. Version 5.5 — stability round
- ✅ S1. Incoming call: duplicate announcements ignored (service + activity), "answered" state read from the engine (survives re-creation), status never downgraded from connected to ringing.
- ✅ S2. TURN fetch can no longer crash or fail a call (STUN fallback, parse errors caught) — both engines.
- ✅ S3. Call foreground service always reaches the foreground (step-down list of service types, plain notification fallback).
- ✅ S4. Group call blank screen: the call screen no longer depends on the group that the chat screen clears when it closes.
- ✅ S5. Screen share: no capture before the projection service is up (Android 14 crash); group audio calls can share; FLAG_SECURE lifted while sharing.
- ✅ S6. Torch request mirrors WebRTC's capture request (frame-rate range etc.). 📱 needs a real-phone check.
- ✅ S7. External share opens the chat and shows a live upload bubble.
- ✅ S8. Sign-in: no silent saved-password lookup at start; saved accounts suggested while typing.
- ✅ S9. Web QR login implemented in the app (scan → confirm account → /web-pair/qr/approve).
- ✅ S10. Post music under the photo + autoplay in the feed; Freesound provider (key).
- ✅ S11. Animated GIF / WebP support (coil-gif) and lossless GIF sending in chats.
- ✅ S12. Web card as a slim strip (stories area + profile menu).
- ⏳ Not done: redesign of the in-call screen, music on video stories, a GIF search picker, "screenshot on = crash" could not be traced to a specific cause (only the screen-share path was found and fixed).

## Y. Version 6.1 — floating nav capsule, call-name fix, B–F audit

**Built new (compiles + lint; NOT tested on a real phone):**
- Floating glass capsule bottom navigation bar (GlowGlass style).
- Call screen: long caller names scale down + ellipsis.

**B–F audit (these already exist — found while tracing, not re-added):**
- B chat: scheduled messages, disappearing messages, read receipts, voice speed (0.5–2x), draft labels, full-screen composer, per-chat lock/archive, message menu.
- C group: animated poll results with percentages, polls builder, group AI tools, catch-up summaries.
- D posts/stories: post bookmarks ("Saved"), photo viewer + download, audio library on posts, tag friends, reactions.
- E AI: AI Studio tools (summarise/rewrite/ideas/translate), admin AI copilot, group summariser.
- F admin: announcements (broadcast) panel, insights dashboard, premium gifts, app promotions + APK upload, remote feature flags.

**Genuinely still missing (needs external key / backend / real-device):**
- GIF picker (provider key), music on video stories, call recording, noise-cancel, live captions, admin live-DAU metrics, APK rollback, voice-to-text (paid), nested comment replies, per-chat theme override UI.

**Admin steps still pending:** publish `firestore.rules` (note sound), publish `database.rules.json`, remove the Pages site, rotate tokens.

## X. Version 6.0 — chat-filter swipe + 6 new themes + full feature audit

**Built new (compiles; NOT tested on a real phone):**
- Swipe left/right on the chat list to cycle All · Unread · Archived · Locked (with a toast).
- 6 new "New 2050" themes (Aurora Prism, Black Opal, Cherry Cola, Ice Glacier, Ember Glow, Orchid Noir).

**Audit result — these idea-list items ALREADY exist (so they were not re-added):**
- Scheduled messages (composer → Schedule), disappearing messages (auto + per-chat timer), read-receipt toggle + hide-my-typing, online/last-seen/show typing privacy, post bookmarks ("Saved" feed filter + bookmark button), pin chats, archive, app lock, notification-content hiding, screenshot protection on sensitive screens, admin app promotions + APK upload, media auto-delete after delivery, post photo viewer + download, 20+ themes, camera filters, notes with sound/reactions/replies, groups hub, audio library, AI Studio / assistant tools, Permission Center, chat backup, Qr contact.

**Still genuinely not built (short list):**
- GIF picker (needs a GIF-provider key), music on video stories, call recording, noise-cancel, live captions, admin live dashboard, bulk broadcast, per-chat theme override UI, nested comment replies, emoji/label reactions shown on the note itself, tablets multi-pane.
- Several need server/rule changes and admin action.

**Admin steps still pending:** publish `firestore.rules` (note sound), publish `database.rules.json`, remove the Pages site, rotate tokens.

## W. Version 5.9 — tools into a menu, top bar clean, loading screen restored

**Built (compiles; NOT tested on a real phone):**
- Removed the in-feed tools/filter row. A new funnel icon in the top bar opens one menu with the filters and tools (ChatFilterMenu).
- Loading screen restored to the app-icon look (LiquidLogoTile + wordmark + waveform).
- Removed the duplicate global-search icon on the Chats tab (the inline search bar is the search).

**Complete idea list — what else can be added (not built):**
- Chat: swipe row between filters; pin/favourite contacts at the top of the list; per-chat theme override; chat themes with auto-cycling colors; scheduled messages; self-destructing messages already exist (expiresAt) but no UI timer picker; message translation already exists.
- Calls: full redesign of the receiving call screen; call queue; call recording (needs permissions + storage); voice-isolating "noise cancel" toggle; live captions; hold music; multi-device handoff.
- Groups: group voice/video already exist — add group polls (done 5.1), group surveys with result charts, recurring group calls, group file vault, mod-only announcements, slow mode, auto-mod word filter.
- Posts/stories: video stories with music (left over), GIF picker (left over), stickers on stories, comments with nested replies, post bookmark collections, view-count analytics for the author.
- AI: AI reply suggestions per chat, AI summariser for long chats/groups, AI composer (rewrite/expand/tone), image captioning for accessibility, voice-to-text in every language, admin AI scheduled reports.
- Privacy/settings: passcode pattern unlock, per-app folder lock, screenshot warning, "who can see my online" control, read-receipt toggle, data usage meter, account deactivation flow.
- Admin: live dashboard (DAU, messages/day, storage used), bulk message broadcast, user-generated uptake charts, remote feature toggles already exist (FlagshipConfig) — extend menu, APK update rollback, staff audit log export.
- Design: animated home feed with scroll-linked parallax, RTL perfect layout, tablet/multi-window tweaks, per-user accent colour, dark AMOLED "true black" extra theme, custom app icon packs.
- Reliability: offline queue already exists — add retry indicator; media compression on send; resumable uploads; presence kick-out accuracy; background call wake-up on more OEMs.
- Monetisation/premium: premium wall with animations, one-time tips, regional pricing, subscription gift cards.

**Still pending admin steps (unchanged):** publish `firestore.rules` (note sound), publish `database.rules.json`, remove the Pages site, rotate tokens.

## V. Version 5.8 — icon tools row, persistent top bar, APK promotions, gallery download

**Built (compiles; NOT tested on a real phone):**
- Chats tab tools are icon-only (no text), so they fit one row. The old "Tools & filters" card is gone.
- The top bar stays visible while scrolling; only the notes/quick-tools header collapses.
- Admin promotions: upload an APK; the download link is set from the upload (Supabase `chat_files`, APK mime).
- Full-screen post viewer: download button for the current photo.
- Loading screen no longer shows the app icon tile (straight to the connecting bar).
- 3 more call filters (Ruby, Lagoon, Champagne); more emojis in the message reaction menu and note reactions.

**Not done / caveats:**
- The "smooth photo switching" in the full-screen viewer already uses an animated pager; pinch-zoom still pans the image once zoomed in.
- Media auto-delete unchanged from 5.7: photos need the admin switch ON; voice/files delete after play/download regardless.
- Call screen receive side kept the 5.7 layout with the new filters; no full re-architecture.

**Ideas found while working (not built):**
- APK promotions should show file size and a progress bar during upload.
- Per-photo caption/sticker in the post viewer.
- A "new design" preview thumbnail in the design switch.

## U. Version 5.7 — design switch, chats tab, notes, promotions

**Built (compiles, lint clean; NOT tested on a real phone):**
- Old/new design switch (user: Settings → Design; admin default: Admin → App design & media). New = theme "dark liquid glass" + liquid backdrop behind every page. Individual screens were not re-laid-out one by one; they take the new colours and backdrop.
- Chats tab: search in the top bar, slim quick bar instead of the "Tools & filters" card, one strip for notes + online people.
- Notes with sound, reactions and replies. Reactions/replies are sent as normal chat messages (no new collection).
- Post photo auto-slide + full-screen viewer (`PostGallery.kt`).
- Admin app promotions (`AppPromotions.kt`, Firestore `app_config/promotions`).
- Optional delete-after-delivery for chat photos (`LocalImageStore.kt`, flag `deleteDeliveredMedia`, default off).
- Comment box, message menu, full-screen composer (1:1 chats only), draft label in chat list.
- 3 bubble styles, 10 call filters, portrait self-preview, caller picture in the call notification, natural time wording, 5 s presence refresh.
- Web version removed from the app UI; `web-companion/` and its deploy script deleted from the repo.

**Admin must do:**
- Publish `firestore.rules` — without it a note's sound is not saved (the note itself still saves).
- The Cloudflare Pages site `convo-chat-companion.pages.dev` is still online; delete the Pages project in the Cloudflare dashboard to take it down.

**Not done in 5.7:**
- Faster call ringing / connecting — not changed (needs measurements on real phones).
- Full-screen composer in group chats; draft label for groups.
- Delete-after-delivery covers photos only (files already had it); voice messages and videos are not covered. With it on, a reinstall or new phone cannot re-download old photos, and photos sent before it was switched on can disappear for the sender.
- Unused code left in place: device-login QR screen, admin web pages.
- Notification redesign beyond the call notification; Home top-bar action redesign beyond the search box.

**Ideas found while working (not built):**
- Note reactions shown on the note itself (needs a new collection + rules).
- Promotion click/impression counters for the admin.
- Per-chat design override when the new design is on.
- Swipe between chat filters; pin favourite people in the notes strip.

## T. Version 5.6 — dark liquid glass
- ✅ T1. Design kit `LiquidGlass.kt`: background ribbons, glass tile, wordmark, waveform, frosted surface.
- ✅ T2. Launch screen, sign-in (dark look) and audio call screen rebuilt on the kit, following the supplied reference images. Checked with rendered screenshots of the launch screen and the kit components.
- ✅ T3. Liquid layer on Permission Center, AI Studio, What's new, incoming group call.
- ✅ T4. Calls blocked while a message request is pending (chat buttons + view-model guard).
- ⏳ Not yet in the new look: Home, chat list, chat screen, settings, profile, admin.

## R. Feature ideas — status
| Idea | Status |
|---|---|
| Search every audio catalogue at once | ✅ 5.4 |
| AI tools drawer inside the assistant | ✅ 5.4 |
| Admin-controlled web / sponsor card | ✅ 5.4 |
| Second delivery channel for calls | ✅ 5.4 |
| Voice-message transcription and translation | ⏳ needs a speech-to-text key on the Worker |
| Group calls for more than 8 people (SFU) | ⏳ needs a media server |
| AI answers across all chats ("when did X send the address?") | ⏳ |
| Scheduled maintenance and scheduled broadcasts in the Copilot | ⏳ |
| Chat folders / smart filters on the chat list | ⏳ |
| Music on video stories and on reels | ⏳ |
| Sponsor slots with click statistics for the admin | ⏳ |
| Encrypted cloud backup with a passphrase | ⏳ |
| Home-screen widgets | ⏳ |
| Automatic UI tests on an emulator in CI | ⏳ |

## N. Ideas for the next rounds (not built yet)
- Voice-message transcription and translation (needs a speech-to-text provider key on the Worker).
- SFU-based group calls for more than 8 people (the Worker already lists an `sfu` route).
- Message search across all chats with AI answers ("when did Rahim send the address?").
- Scheduled maintenance / scheduled broadcasts in the Admin Copilot.
- Chat folders and smart filters (Unread, Groups, Calls) on the chat list.
- End-to-end encrypted cloud backup with a user passphrase.
- Home-screen widgets (unread chats, quick AI) and app shortcuts for favourite contacts.
- Automated UI tests on an emulator in CI for the call and notification flows.

## K. One-time server steps for the admin
1. **Worker**: Admin → Server health → "Update Worker" (the app bundles the new `cloudflare-worker.js`, API 55). Needed for user e-mails and for the `recipientUid` push field.
2. **Realtime Database rules**: publish `database.rules.json` (adds `groupCalls/$roomId/memberIds/$uid`), so non-host participants can add people.

## L. Still to verify on real devices 📱
- Group call audio/video between 3+ phones, including the audio → video switch.
- Floating bubble on MIUI / ColorOS (they need "Display pop-up windows while running in the background").
- Front-LED detection on phones that have a selfie flash.
- Account switching with Google sign-in accounts (password accounts switch in one tap; Google accounts open the sign-in screen).
