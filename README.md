# Private Chat 💬

A private, Instagram-style dark-themed chat app for two people.

Built with pure HTML, CSS & JavaScript + Firebase (Auth + Firestore).

> **Current mode: Text-only** (free Spark plan)  
> Photos, videos and voice notes are disabled because Firebase Storage requires the Blaze plan.  
> You can enable media later by upgrading to Blaze — the code is ready for it.

## Features (available now)

- **Dark Instagram-like UI**
- **Real-time text messaging**
- **Typing indicators**
- **Read receipts** (blue double ticks)
- Email/password authentication
- Fully responsive

## Quick Start

### 1. Firebase setup (you already created the project “chatty”)

1. **Add a Web app**
   - Project Overview → **+ Add app** → Web (`</>`)
   - Register the app and **copy the `firebaseConfig` object**

2. **Enable Authentication**
   - Build → Authentication → Get started
   - Sign-in method → **Email/Password** → Enable → Save

3. **Create Firestore Database**
   - Build → Firestore Database → Create database
   - Start in **test mode** → Choose location → Enable

4. **Paste your config**
   - Open `firebase-config.js` in this repo
   - Replace the placeholder with the real config you copied

### 2. Firestore Security Rules

Firestore Database → **Rules** tab → paste this → **Publish**:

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

### 3. Run / Deploy

**Local**
```bash
python -m http.server 8000
```
Open http://localhost:8000

**GitHub Pages**
1. Repo Settings → Pages → Source: Deploy from branch `main` / root
2. Live at https://subhadip2217.github.io/equation-grapher

**Vercel** — just import the repo (no build needed).

## How to use with your partner

1. Both open the site
2. Create accounts with **different emails**
3. You automatically join the same private chat room
4. Start texting

## Later: Enable photos / videos / voice notes

1. Upgrade the Firebase project to **Blaze** plan (has a large free tier)
2. Enable **Storage**
3. Tell me — I will re-enable the media code in one minute

## Project Structure

```
├── index.html
├── style.css
├── app.js
├── firebase-config.js   ← paste your keys here
├── README.md
└── LICENSE
```

## License

MIT

---

Made for private conversations ❤️
