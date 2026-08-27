# Private Chat 💬

A private, Instagram-style dark-themed chat app for two people.

Built with pure HTML, CSS & JavaScript + Firebase (Auth, Firestore, Storage, FCM).

## Features

- **Dark Instagram-like UI** — black background, rounded bubbles, smooth animations
- **Real-time messaging**
- **Photos & Videos** — upload from gallery or camera
- **Voice notes** — hold to record, release to send
- **Typing indicators**
- **Read receipts** (blue ticks)
- **Push notifications** (basic FCM setup included)
- Email/password authentication
- Fully responsive (works on phone & desktop)

## Quick Start

### 1. Create a free Firebase project

1. Go to [https://console.firebase.google.com](https://console.firebase.google.com)
2. Create a new project
3. Enable **Authentication** → Sign-in method → **Email/Password**
4. Create a **Firestore Database** (start in test mode for now, then lock rules down)
5. Enable **Storage**
6. (Optional but recommended) Enable **Cloud Messaging** for push notifications
7. Project Settings → Your apps → Add web app → copy the `firebaseConfig` object

### 2. Add your Firebase config

Open `firebase-config.js` and replace the placeholder with your real config.

### 3. Firestore Security Rules

Firebase Console → Firestore → Rules:

```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{userId} {
      allow read, write: if request.auth != null && request.auth.uid == userId;
    }
    match /chats/{chatId} {
      allow read, write: if request.auth != null;
    }
    match /chats/{chatId}/messages/{messageId} {
      allow read, write: if request.auth != null;
    }
    match /typing/{docId} {
      allow read, write: if request.auth != null;
    }
  }
}
```

Storage rules (Storage → Rules):

```
rules_version = '2';
service firebase.storage {
  match /b/{bucket}/o {
    match /chat-media/{allPaths=**} {
      allow read, write: if request.auth != null;
    }
  }
}
```

### 4. Run locally

```bash
python -m http.server 8000
# or
npx serve .
```

Open http://localhost:8000

### 5. Deploy

**GitHub Pages**
1. Settings → Pages → Source: Deploy from branch `main` / root
2. Live at `https://subhadip2217.github.io/equation-grapher`

**Vercel** — import the repo (no build command needed).

> Push notifications work reliably only on HTTPS.

## How to use with your partner

1. Both open the site
2. Create accounts with different emails
3. You automatically join the same private chat room
4. Start chatting (text, photos, videos, voice notes)

## Project Structure

```
├── index.html
├── style.css
├── app.js
├── firebase-config.js   ← paste your keys here
├── README.md
└── LICENSE
```

## Security Notes

- Keep the repository private if possible, or restrict Firebase keys by domain.
- Tighten the Firestore & Storage rules after testing.
- This is meant for private use only.

## License

MIT

---

Made for private conversations ❤️
