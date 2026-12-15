# Rules Publish Guide — v6.3.0 (বাংলা, ধাপে ধাপে)


> **v6.9.0 note:** additive — `expiresAfterDays` (0–365) queue create-এ,
> `defaultExpiryDays` agentKeys-এ। `app_config/reels` (blur/expiry setting)
> আগের generic app_config rule-এই চলে (signed-in read, admin write) —
> আলাদা rule লাগে না। Worker API 62।
>
> **v6.7.0 note:** `firestore.rules`-এ additive agent collection যোগ হয়েছে —
> `agentKeys` (শুধু hash, admin-only), `agentAuditLog` (admin read-only),
> `agentCallRequests`, `agentThreads/messages`। Worker দিয়ে Agent API rules
> publish ছাড়াই চলবে (service account bypass), কিন্তু admin app-এ key
> generate/audit/call-request দেখতে নতুন rules publish লাগবে।
> **RTDB rules-এ কোনো বদল নেই।** আগের publish order-ই চলবে।
>
> **v6.6.0 note:** `firestore.rules`-এ শুধু একটা additive বদল —
> `reel_import_queue` create-এর `hasOnly` list-এ `expiresAfterMonths`
> (মান 0/1/2/3)। Worker দিয়ে import হলে rules লাগে না (service account),
> কিন্তু in-app fallback-এর জন্য নতুন rules publish করা ভালো। আগের
> publish order-ই চলবে।

⚠️ **সবচেয়ে জরুরি কথা:** repo-তে rules লিখলেই সুরক্ষা চালু হয় না।
Firebase Console-এ publish না করা পর্যন্ত পুরনো rules-ই চলবে। নিচের ক্রম
ভুল করলে directory ফাঁকা দেখাতে পারে বা push বন্ধ হতে পারে — ক্রম মেনে চলো।

## ক্রম (এই order-এই করো)

### ধাপ ১ — Worker update করো (সবার আগে)
App-এ Admin → Server health → **Update Worker** (bundled Worker API v56)।
এতে push-by-uid চালু হয়: sender আর recipient-এর FCM token পড়ে না,
Worker নিজে server থেকে token খুঁজে পাঠায়। পুরনো app-ও চলবে, কারণ তারা
আগে থেকেই `recipientUid` পাঠায়।
যাচাই: Server health-এ "All systems ready · API v56" দেখা উচিত।

### ধাপ ২ — নতুন app (v6.3.0) নিজে install করে একবার খোলো
Login থাকলে app নিজে তোমার public profile mirror (`publicProfiles`) বানিয়ে
নেবে। অন্য user-রাও নতুন app খুললেই mirror হয়ে যাবে।

### ধাপ ৩ — Backfill চালাও (ঘুমন্ত user-দের জন্য)
Admin → Server health → **Privacy split backfill (v6.3)** → "Run backfill now"।
এটা সব user-এর public profile + phone index + token doc বানিয়ে দেবে।
"Done: N public profiles…" দেখলে ঠিক আছে। আবার চালালেও ক্ষতি নেই।

### ধাপ ৪ — Firestore index বানাও (posts feed-এর জন্য)
Firebase Console → Firestore Database → Indexes → Composite → Add index:
Collection `posts`, fields: `isPrivate` Ascending, `timestamp` Descending।
(Repo-তে `firestore.indexes.json`-ও আছে; CLI থাকলে `firebase deploy --only firestore:indexes`।)
Index তৈরি হতে কয়েক মিনিট লাগতে পারে — "Enabled" হওয়া পর্যন্ত অপেক্ষা করো।

### ধাপ ৫ — Firestore rules publish করো
Firebase Console → Firestore Database → Rules → repo-র `firestore.rules`
ফাইলের পুরো লেখা paste করে **Publish**।
⚠️ Admin account-এর e-mail verified থাকতে হবে (Google login হলে verified-ই
থাকে)। Verified না হলে admin কাজ আটকে যাবে — তখন rollback করে আগে verify করো।

### ধাপ ৬ — Realtime Database rules publish করো
Firebase Console → Realtime Database → Rules → repo-র `database.rules.json`
paste করে **Publish**।

### ধাপ ৭ — যাচাই checklist (দুটো ফোন/অ্যাকাউন্ট হলে ভালো)
- [ ] Directory/search-এ সব user দেখা যাচ্ছে (নাম, ছবি, bio)
- [ ] অন্যের profile খুলছে; জন্মতারিখ (dob) আর দেখা যাচ্ছে না — এটা ইচ্ছাকৃত
- [ ] Message পাঠালে push notification আসছে (app বন্ধ থাকলেও)
- [ ] Notification থেকে reply দিলে অপর পক্ষ push পাচ্ছে
- [ ] Audio/video call ring হচ্ছে
- [ ] Group chat + group call join bar কাজ করছে
- [ ] Posts feed লোড হচ্ছে; নিজের private post শুধু নিজে দেখছো
- [ ] Follow / friend request accept কাজ করছে, follower count বদলাচ্ছে
- [ ] Admin: user directory, premium দেওয়া, broadcast push কাজ করছে
- [ ] Contact discovery (phone) match দেখাচ্ছে

### পুরনো app version-এর কী হবে?
Rules publish-এর পর পুরনো (≤6.2) app-এ directory ফাঁকা, push পাঠানো বন্ধ,
contact discovery বন্ধ হয়ে যাবে (receive ঠিক থাকবে)। তাই সবাইকে v6.3.0-তে
update করতে বলো; flagship config-এ minimum version / update notice দিলে ভালো।

## কী কী সুরক্ষিত হলো
- `users/{uid}` এখন শুধু owner + admin/staff পড়তে পারে। dob, FCM token,
  phoneHash, blocked list, device info, MFA, ban তথ্য আর সবার কাছে যায় না।
- Directory পড়ে `publicProfiles` থেকে — শুধু public field। Premium/verified
  badge ভুয়া করা যায় না (canonical profile-এর সঙ্গে মিলিয়ে যাচাই হয়)।
- Push: token server-side resolve হয়; অন্যের token দিয়ে push, নাম ভাঁড়ানো,
  blocked user-কে push — সব বন্ধ।
- RTDB DM chat-এ নিজেকে member বানিয়ে ঢোকা বন্ধ; message-এ senderId বাঁধা,
  অন্যের message edit/delete বন্ধ।
- Private post শুধু লেখক পড়তে পারে (app + Worker public link দুটোতেই)।
- Phone hash bulk dump বন্ধ (phone_index get-only)।

## এখনো যা বাকি (সৎ তালিকা)
- Message এখনো plaintext (E2EE নয়) — আলাদা বড় কাজ।
- `app_config/flagship`-এ audio API key signed-in user পড়তে পারে; key গুলো
  `admin_secrets`-এ সরিয়ে Worker proxy করা পরের ধাপ।
- `app_config/admin_ai_reply`-এর prompt signed-in readable (sender app-এর
  enabled check-এর জন্য)।
- Banned user rules-এ আটকায় না; Worker Auth disable-ই ভরসা।
- Group-এর ভিতরে member "system" message ভাঁড়াতে পারে (নিজের group-এই সীমিত)।

## Rollback (কিছু ভাঙলে)
Console-এ নিচের পুরনো rules paste করে publish করলেই আগের অবস্থা ফিরবে।
App/Worker নতুন থাকলেও পুরনো rules-এ চলবে।

### পুরনো firestore.rules
```text
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    function signedIn() { return request.auth != null; }
    function owner(uid) { return signedIn() && request.auth.uid == uid; }
    function isAdmin() { return signedIn() && request.auth.token.email == 'mr4425390@gmail.com'; }
    // Sub-admins (staff): the admin sets users/{uid}.staffRole = 'sub_admin' + staffPermissions.
    function staffCan(permission) {
      return signedIn() && (isAdmin() || (
        get(/databases/$(database)/documents/users/$(request.auth.uid)).data.get('staffRole', '') == 'sub_admin'
        && permission in get(/databases/$(database)/documents/users/$(request.auth.uid)).data.get('staffPermissions', [])));
    }

    match /users/{uid} {
      allow read: if signedIn();
      allow create: if owner(uid)
        && request.resource.data.get('staffRole', '') == ''
        && request.resource.data.get('staffPermissions', []).size() == 0
        && request.resource.data.get('mfaEnabled', false) == false
        && (request.resource.data.role == null || request.resource.data.role == 'user' || request.auth.token.email == 'mr4425390@gmail.com')
        && (request.resource.data.isPremium == null || request.resource.data.isPremium == false ||
          (request.resource.data.isPremium == true && request.resource.data.premiumPlan == 'trial'
            && request.resource.data.premiumTrialClaimed == true && request.resource.data.premiumSource == 'signup_trial'
            && request.resource.data.premiumUntil <= request.time.toMillis() + 1211400000));
      allow delete: if owner(uid);
      allow update: if (owner(uid)
        && request.resource.data.role == resource.data.role
        && !request.resource.data.diff(resource.data).affectedKeys().hasAny(['isPremium', 'premiumPlan', 'premiumUntil', 'premiumApprovedAt', 'premiumTrialClaimed', 'premiumSource', 'staffRole', 'staffPermissions', 'staffTitle', 'mfaEnabled', 'mfaMethod', 'banned', 'forceLogoutAt']))
        // "Sign out of all devices" fallback: an owner may only move their own forceLogoutAt forward to ~now.
        || (owner(uid)
          && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['forceLogoutAt'])
          && request.resource.data.forceLogoutAt is int
          && request.resource.data.forceLogoutAt > resource.data.get('forceLogoutAt', 0)
          && request.resource.data.forceLogoutAt <= request.time.toMillis() + 120000)
        || request.auth.token.email == 'mr4425390@gmail.com'
        // Sub-admins: profile moderation with "users", Premium changes with "premium"; never other staff.
        || (staffCan('users') && resource.data.get('staffRole', '') == '' && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['role', 'name', 'username', 'profileImageUrl', 'coverImageUrl', 'bio', 'forceLogoutAt']))
        || (staffCan('premium') && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['isPremium', 'premiumPlan', 'premiumUntil', 'premiumApprovedAt', 'premiumSource']))
        || (
        signedIn()
        && exists(/databases/$(database)/documents/friend_requests/$(uid + "_" + request.auth.uid))
        && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['friends'])
        && request.auth.uid in request.resource.data.friends
      ) || (
        signedIn()
        && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['followers'])
        && (request.auth.uid in request.resource.data.followers || request.auth.uid in resource.data.followers)
      );

      match /notifications/{notificationId} {
        allow read, delete: if owner(uid);
        allow create: if signedIn()
          && request.resource.data.actorId == request.auth.uid
          && request.resource.data.ownerId == uid;
      }
    }

    // Notes are separate from the broadly readable profile doc so this rule can enforce friends-only access.
    match /user_notes/{uid} {
      allow read: if owner(uid) || (signedIn()
        && request.auth.uid in get(/databases/$(database)/documents/users/$(uid)).data.get('friends', []));
      allow create, update: if owner(uid)
        && request.resource.data.keys().hasAll(['note', 'noteAt'])
        && request.resource.data.keys().hasOnly(['note', 'noteAt', 'audioUrl', 'audioTitle', 'audioArtist'])
        && request.resource.data.get('audioUrl', '') is string && request.resource.data.get('audioUrl', '').size() <= 600
        && request.resource.data.get('audioTitle', '') is string && request.resource.data.get('audioTitle', '').size() <= 80
        && request.resource.data.get('audioArtist', '') is string && request.resource.data.get('audioArtist', '').size() <= 80
        && request.resource.data.note is string
        && request.resource.data.note.size() <= 80
        && request.resource.data.noteAt is int
        && request.resource.data.noteAt <= request.time.toMillis() + 120000;
      allow delete: if owner(uid);
    }

    // Private per-user settings (quick replies, …): only the owner can read or write.
    match /user_private/{uid}/{document=**} {
      allow read, write: if signedIn() && request.auth.uid == uid;
    }

    match /fcm_tokens/{uid} {
      allow create, update, delete: if owner(uid);
      allow read: if owner(uid); // Worker service account bypasses client rules.
    }

    // Clients may acknowledge their own push/probe only. The Worker service account
    // owns presence leases and admin reads; client writes cannot extend onlineUntil.
    match /presence/{uid} {
      allow read: if owner(uid);
      allow create: if owner(uid)
        && request.resource.data.keys().hasOnly(['lastPushReceivedAt', 'lastProbeReceivedAt', 'lastProbeId'])
        && request.resource.data.lastPushReceivedAt == request.time
        && (!('lastProbeReceivedAt' in request.resource.data)
          || request.resource.data.lastProbeReceivedAt == request.time)
        && (!('lastProbeId' in request.resource.data)
          || (request.resource.data.lastProbeId is string && request.resource.data.lastProbeId.size() <= 128));
      allow update: if owner(uid)
        && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['lastPushReceivedAt', 'lastProbeReceivedAt', 'lastProbeId'])
        && request.resource.data.lastPushReceivedAt == request.time
        && (!request.resource.data.diff(resource.data).affectedKeys().hasAny(['lastProbeReceivedAt'])
          || request.resource.data.lastProbeReceivedAt == request.time)
        && (!request.resource.data.diff(resource.data).affectedKeys().hasAny(['lastProbeId'])
          || (request.resource.data.lastProbeId is string && request.resource.data.lastProbeId.size() <= 128));
      allow delete: if owner(uid);
    }

    match /friend_requests/{requestId} {
      allow create: if signedIn() && request.resource.data.senderId == request.auth.uid;
      allow read, delete: if signedIn() &&
        (resource.data.senderId == request.auth.uid || resource.data.receiverId == request.auth.uid);
      allow update: if false;
    }

    match /message_requests/{requestId} {
      allow create: if signedIn() && request.resource.data.senderId == request.auth.uid;
      allow read, delete: if signedIn() &&
        (resource.data.senderId == request.auth.uid || resource.data.receiverId == request.auth.uid);
      allow update: if false;
    }

    // Storage routing contains only public URL/provider/bucket metadata so new users can
    // select a profile photo before account creation. It must never contain a secret key.
    match /app_config/storage {
      allow read: if true;
      allow write: if signedIn() && request.auth.token.email == 'mr4425390@gmail.com';
    }

    // Admin-only secrets (AI provider API keys). Never readable by regular users; the
    // Worker / Edge Function read it with the service account.
    // Admin audit trail: admin-only, append-only.
    match /admin_audit/{entryId} {
      allow read: if isAdmin();
      allow create: if isAdmin() || (signedIn() && get(/databases/$(database)/documents/users/$(request.auth.uid)).data.get('staffRole', '') == 'sub_admin' && request.resource.data.by == request.auth.uid);
      allow update, delete: if false;
    }

    match /admin_secrets/{documentId} {
      allow read, write: if signedIn() && request.auth.token.email == 'mr4425390@gmail.com';
    }

    // Live location shares: the sender writes, both chat members read.
    match /live_locations/{shareId} {
      allow read: if signedIn() && (request.auth.uid == resource.data.senderId || request.auth.uid == resource.data.recipientId);
      allow create: if signedIn() && request.resource.data.senderId == request.auth.uid;
      allow update, delete: if signedIn() && resource.data.senderId == request.auth.uid;
    }

    // Sign-up / sign-in methods (phone or e-mail) must be readable on the login screen.
    match /app_config/auth_public {
      allow read: if true;
    }

    match /app_config/{documentId} {
      allow read: if signedIn();
      allow write: if isAdmin() || (documentId == 'announcement' && staffCan('announce'));
    }

    // Admin-managed chat background gallery. Images live in storage; this collection only
    // holds public URLs and labels.
    match /chatBackgrounds/{backgroundId} {
      allow read: if signedIn();
      allow create, update: if signedIn() && request.auth.token.email == 'mr4425390@gmail.com'
        && request.resource.data.url is string && request.resource.data.url.matches('https://.*')
        && request.resource.data.name is string && request.resource.data.name.size() <= 60;
      allow delete: if signedIn() && request.auth.token.email == 'mr4425390@gmail.com';
    }

    match /feature_requests/{requestId} {
      allow create: if signedIn() && request.resource.data.requesterId == request.auth.uid;
      allow read: if signedIn() && (resource.data.requesterId == request.auth.uid || staffCan('support'));
      allow update, delete: if staffCan('support');
    }

    match /premium_requests/{requestId} {
      allow create: if signedIn()
        && request.resource.data.userId == request.auth.uid
        && request.resource.data.status == 'pending'
        && request.resource.data.transactionId is string
        && request.resource.data.transactionId.size() >= 6;
      allow read: if signedIn() && (resource.data.userId == request.auth.uid || staffCan('premium'));
      allow update, delete: if staffCan('premium');
    }

    // Admin polls: everyone reads, only the admin creates/ends them. Voters may only bump the
    // aggregate counters, and each vote document is readable by its voter and the admin.
    match /polls/{pollId} {
      allow read: if signedIn();
      allow create, delete: if signedIn() && request.auth.token.email == 'mr4425390@gmail.com';
      allow update: if signedIn() && (
        request.auth.token.email == 'mr4425390@gmail.com'
        || (resource.data.active == true
            && resource.data.endsAt > request.time.toMillis()
            && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['counts', 'totalVotes']))
      );
      match /votes/{voterId} {
        allow read: if signedIn() && (request.auth.uid == voterId || request.auth.token.email == 'mr4425390@gmail.com');
        allow create, update: if owner(voterId)
          && request.resource.data.optionIndex is int
          && get(/databases/$(database)/documents/polls/$(pollId)).data.active == true
          && get(/databases/$(database)/documents/polls/$(pollId)).data.endsAt > request.time.toMillis();
        allow delete: if signedIn() && request.auth.token.email == 'mr4425390@gmail.com';
      }
    }

    match /posts/{postId} {
      allow read: if signedIn();
      allow create: if signedIn() && request.resource.data.senderId == request.auth.uid;
      allow update: if signedIn() && (
        resource.data.senderId == request.auth.uid
        || request.resource.data.diff(resource.data).affectedKeys().hasOnly(['likes', 'comments', 'reactions', 'shares'])
      );
      allow delete: if signedIn() && (resource.data.senderId == request.auth.uid || staffCan('posts'));
    }

    match /stories/{storyId} {
      allow read: if signedIn();
      allow create: if signedIn() && request.resource.data.senderId == request.auth.uid;
      allow update: if signedIn() && (
        resource.data.senderId == request.auth.uid
        || request.resource.data.diff(resource.data).affectedKeys().hasOnly(['views', 'viewers', 'reactions', 'comments'])
      );
      allow delete: if signedIn() && (resource.data.senderId == request.auth.uid || staffCan('posts'));
    }

    match /groups/{groupId} {
      allow read: if signedIn() && request.auth.uid in resource.data.members;
      allow create: if signedIn() && request.auth.uid in request.resource.data.members;
      allow update: if signedIn() && request.auth.uid in resource.data.members;
      allow delete: if signedIn() && resource.data.createdBy == request.auth.uid;
      match /messages/{messageId} {
        allow read: if signedIn()
          && request.auth.uid in get(/databases/$(database)/documents/groups/$(groupId)).data.members;
        allow create: if signedIn()
          && request.auth.uid in get(/databases/$(database)/documents/groups/$(groupId)).data.members
          && request.resource.data.senderId == request.auth.uid;
        allow update: if signedIn()
          && resource.data.senderId == request.auth.uid;
        allow delete: if signedIn() && resource.data.senderId == request.auth.uid;
      }
    }
  }
}
```

### পুরনো database.rules.json
```json
{
  "rules": {
    ".read": false,
    ".write": false,
    "config": {
      ".read": "auth != null",
      "app_settings": {
        ".write": "auth != null && auth.token.email === 'mr4425390@gmail.com'"
      },
      "flagship": {
        ".write": "auth != null && auth.token.email === 'mr4425390@gmail.com'"
      }
    },
    "profileViews": {
      "$ownerUid": {
        ".read": "auth != null && auth.uid === $ownerUid",
        "$viewerUid": {
          ".write": "auth != null && ((auth.uid === $viewerUid && $viewerUid !== $ownerUid && newData.exists()) || (auth.uid === $ownerUid && !newData.exists()))",
          ".validate": "!newData.exists() || (newData.hasChildren(['viewerId', 'timestamp']) && newData.child('viewerId').val() === $viewerUid && newData.child('timestamp').isNumber() && newData.child('timestamp').val() <= now + 60000 && (!newData.child('viewerName').exists() || (newData.child('viewerName').isString() && newData.child('viewerName').val().length <= 80)) && (!newData.child('viewerImage').exists() || (newData.child('viewerImage').isString() && newData.child('viewerImage').val().length <= 600)) && (!newData.child('viewerUsername').exists() || (newData.child('viewerUsername').isString() && newData.child('viewerUsername').val().length <= 40)))"
        }
      }
    },
    "status": {
      ".read": "auth != null",
      "$uid": {
        ".write": "auth != null && auth.uid === $uid"
      }
    },
    "typing": {
      "$chatId": {
        ".read": "auth != null && $chatId.contains(auth.uid)",
        "$uid": {
          ".write": "auth != null && auth.uid === $uid && $chatId.contains(auth.uid)"
        }
      }
    },
    "voiceRecording": {
      "$chatId": {
        ".read": "auth != null && $chatId.contains(auth.uid)",
        "$uid": {
          ".write": "auth != null && auth.uid === $uid && $chatId.contains(auth.uid)"
        }
      }
    },
    "uploads": {
      "$chatId": {
        ".read": "auth != null && $chatId.contains(auth.uid)",
        "$uid": {
          ".write": "auth != null && auth.uid === $uid && $chatId.contains(auth.uid)"
        }
      }
    },
    "unread_counts": {
      "$recipientUid": {
        ".read": "auth != null && auth.uid === $recipientUid",
        "$senderUid": {
          ".write": "auth != null && (auth.uid === $recipientUid || auth.uid === $senderUid)",
          ".validate": "newData.isNumber() && newData.val() >= 0"
        }
      }
    },
    "notifications": {
      "$uid": {
        ".read": "auth != null && auth.uid === $uid",
        ".write": "auth != null && (auth.uid === $uid || newData.child('senderId').val() === auth.uid)",
        ".validate": "newData.hasChildren(['senderId', 'timestamp']) && newData.child('senderId').isString() && newData.child('timestamp').isNumber()"
      }
    },
    "delivery_receipts": {
      "$recipientUid": {
        ".read": "auth != null && auth.uid === $recipientUid",
        "$chatId": {
          ".write": "auth != null && $chatId.contains(auth.uid)",
          "$messageId": {
            ".validate": "newData.hasChild('seen') || newData.hasChild('delivered')"
          }
        }
      }
    },
    "online_watch": {
      "$target": {
        ".read": "auth != null && auth.uid === $target",
        ".write": "auth != null && auth.uid === $target",
        "$watcher": {
          ".write": "auth != null && auth.uid === $watcher"
        }
      }
    },
    "chat_settings": {
      "$chatId": {
        ".read": "auth != null && $chatId.contains(auth.uid)",
        ".write": "auth != null && $chatId.contains(auth.uid)",
        "theme": {
          ".validate": "newData.isString() && newData.val().length <= 32"
        },
        "quickReaction": {
          ".validate": "newData.isString() && newData.val().length <= 32"
        }
      }
    },
    "chats": {
      "$chatId": {
        ".read": "auth != null && ($chatId.contains(auth.uid) || data.child('members').child(auth.uid).val() === true)",
        ".write": "auth != null && ($chatId.contains(auth.uid) || data.child('members').child(auth.uid).val() === true || newData.child('members').child(auth.uid).val() === true)",
        "members": {
          "$uid": {
            ".validate": "$uid === auth.uid || $chatId.contains($uid)"
          }
        },
        "messages": {
          ".read": "auth != null && ($chatId.contains(auth.uid) || data.parent().child('members').child(auth.uid).val() === true)",
          ".write": "auth != null && ($chatId.contains(auth.uid) || data.parent().child('members').child(auth.uid).val() === true)",
          ".indexOn": [
            "timestamp"
          ],
          "$messageId": {
            ".validate": "newData.hasChildren(['messageId', 'senderId', 'timestamp']) && newData.child('messageId').val() === $messageId && newData.child('senderId').isString() && newData.child('timestamp').isNumber()"
          }
        }
      }
    },
    "calls": {
      "$callId": {
        ".read": "auth != null && (data.child('callerId').val() === auth.uid || data.child('calleeId').val() === auth.uid)",
        ".write": "auth != null && ((!data.exists() && newData.child('callerId').val() === auth.uid) || data.child('callerId').val() === auth.uid || data.child('calleeId').val() === auth.uid)",
        ".indexOn": [
          "status",
          "createdAt",
          "expiresAt"
        ]
      }
    },
    "groupCalls": {
      "$roomId": {
        ".read": "auth != null && (data.child('memberIds').child(auth.uid).val() === true || data.child('hostId').val() === auth.uid)",
        ".write": "auth != null && ((!data.exists() && newData.child('memberIds').child(auth.uid).val() === true && newData.child('hostId').val() === auth.uid) || data.child('hostId').val() === auth.uid)",
        ".indexOn": [
          "status",
          "createdAt",
          "expiresAt"
        ],
        "status": {
          ".write": "auth != null && (data.parent().child('memberIds').child(auth.uid).val() === true || data.parent().child('hostId').val() === auth.uid)",
          ".validate": "newData.isString()"
        },
        "lastActiveAt": {
          ".write": "auth != null && (data.parent().child('memberIds').child(auth.uid).val() === true || data.parent().child('hostId').val() === auth.uid)",
          ".validate": "newData.isNumber() || newData.val() === null"
        },
        "participants": {
          "$uid": {
            ".write": "$uid === auth.uid || data.parent().parent().child('hostId').val() === auth.uid",
            ".validate": "newData.hasChildren(['uid', 'name', 'video', 'muted']) && ($uid === auth.uid || data.parent().parent().child('hostId').val() === auth.uid)",
            "hostMuted": {
              ".validate": "newData.isBoolean()"
            },
            "removed": {
              ".validate": "newData.isBoolean()"
            }
          }
        },
        "meetingState": {
          "captionsEnabled": {
            ".write": "auth != null && data.parent().parent().child('hostId').val() === auth.uid",
            ".validate": "newData.isBoolean()"
          },
          "recording": {
            ".write": "auth != null && data.parent().parent().child('hostId').val() === auth.uid",
            ".validate": "newData.isBoolean()"
          }
        },
        "signals": {
          "$targetUid": {
            ".write": "auth != null && (data.parent().parent().parent().child('memberIds').child(auth.uid).val() === true || data.parent().parent().parent().child('hostId').val() === auth.uid)",
            ".validate": "$targetUid === auth.uid || data.parent().parent().parent().child('memberIds').child(auth.uid).val() === true"
          }
        },
        "memberIds": {
          "$uid": {
            ".write": "auth != null && (data.parent().parent().child('memberIds').child(auth.uid).val() === true || data.parent().parent().child('hostId').val() === auth.uid)",
            ".validate": "newData.isBoolean()"
          }
        }
      }
    }
  }
}
```

## Rules test matrix (হাতে যাচাইয়ের জন্য)
| কে | কী চেষ্টা | প্রত্যাশা |
|---|---|---|
| Signed-in user A | `users/B` read | ❌ deny |
| A | `publicProfiles` list | ✅ allow (private field নেই) |
| A | নিজের publicProfiles-এ isPremium=true (canonical-এ false) | ❌ deny |
| A | `phone_index` list/query | ❌ deny; একটা hash get ✅ |
| A | `fcm_tokens/B` read | ❌ deny |
| A | B-এর followers-এ নিজেকে যোগ | ✅; B-এর পুরো list বদল ❌ |
| A | B-এর private post read | ❌ deny |
| A | group-এ member না হয়ে messages read | ❌ deny |
| A (member) | group থেকে creator-কে remove | ❌ deny |
| A | RTDB অন্যের DM chat-এ members-এ নিজেকে যোগ | ❌ deny |
| A | RTDB message-এ senderId=B | ❌ deny |
| A | B-এর message edit/delete | ❌ deny |
| Admin (verified) | users list, premium, broadcast | ✅ allow |

---

## v6.5.0 — Link Import + Reels (Worker API 57)

YouTube/TikTok (+Vimeo/Dailymotion) লিংক import, drip queue আর user submission
চালু করতে এই ক্রমে করো:

### ধাপ ১ — Worker update (সবার আগে)
Admin → Server health → **Update Worker**। যাচাই: "API v57" দেখা উচিত।
Worker update না করলেও Admin import app-এর ভেতর দিয়ে (in-app fallback)
চলবে, কিন্তু queue/drip/user-submit server-side হবে না — Admin screen-এ
কোন path ব্যবহার হলো তা দেখাবে।

### ধাপ ২ — Cloudflare Cron Trigger চালু করো (drip-এর জন্য জরুরি)
Cloudflare Dashboard → Workers & Pages → `convo-chat-companion` →
Settings → Triggers → Cron Triggers → Add → `*/15 * * * *`।
⚠️ Cron trigger না দিলে drip queue-র item নিজে নিজে publish হবে না
(Admin থেকে "Publish now" দিলে হবে)। Repo-তে কোনো cron config নেই,
এটা dashboard থেকেই দিতে হয়।

### ধাপ ৩ — Firestore rules publish করো
Firebase Console → Firestore Database → Rules → repo-র `firestore.rules`
paste করে **Publish**। v6.5-এ যা বদলালো:
- নতুন `reel_import_queue` collection: staff('posts') সব পড়তে/বদলাতে পারে;
  সাধারণ user শুধু নিজের `pending_review` submission তৈরি করতে পারে
  (limited fields), অন্যেরটা পড়তে পারে না।
- `posts` create/update শক্ত করা হয়েছে: admin/staff('posts') ছাড়া কেউ
  `isAdminReel` / `embedUrl` / `provider` / `providerVideoId` বসাতে পারবে না।
  পুরনো app-এর normal post-এ এসব field খালি থাকে, তাই পুরনো app ভাঙবে না।

### ধাপ ৪ — যাচাই
- [ ] Admin → Reels & TikTok → Admin Reels Library দেখা যাচ্ছে
- [ ] ২-৩টা TikTok/YouTube লিংক import → Reels tab-এ play হচ্ছে (muted, tap-এ sound)
- [ ] একই লিংক আবার import → "duplicate", like/comment মুছে যায়নি
- [ ] Drip দিয়ে import → queue-তে "Queued", cron-এর পর publish
- [ ] অন্য account থেকে Reels → link icon → submit → Admin-এ Pending-এ এসেছে,
      Approve করলে Reels-এ দেখাচ্ছে
- [ ] Imported reel home feed-এ নেই (Post Everywhere off থাকলে)

পুরনো app (≤6.4) imported reel দেখতেই পাবে না — এটা ইচ্ছাকৃত, কোনো crash নেই।

## v6.5.1 — post field-name hotfix (Worker API 58)

নতুন rules publish লাগবে না। v6.5.1 থেকে post explicit map দিয়ে লেখা হয়
(`isPrivate`/`isReel` ঠিক নামে); পুরনো doc (`private`/`reel`) অ্যাপ খুললেই
নিজের post self-heal হয়ে যাবে। Worker update করলে (API 58) public post/reel
page পুরনো `private: true` post-ও লুকিয়ে রাখবে। Feed-এর composite index
(`isPrivate` + `timestamp`) না থাকলেও এখন fallback query-তে feed চলবে,
তবু index বানিয়ে রাখা ভালো (ধাপ ৪)।
