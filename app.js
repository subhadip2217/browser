import { firebaseConfig } from './firebase-config.js';

import { initializeApp } from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js';
import {
  getAuth,
  createUserWithEmailAndPassword,
  signInWithEmailAndPassword,
  signOut,
  onAuthStateChanged,
  updateProfile
} from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js';
import {
  getFirestore,
  collection,
  doc,
  setDoc,
  addDoc,
  updateDoc,
  onSnapshot,
  query,
  orderBy,
  serverTimestamp
} from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js';

// ========== INIT ==========
const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app);

// Fixed chat room for the two of you
const CHAT_ID = 'private-couple-chat';

// ========== DOM ==========
const authScreen = document.getElementById('auth-screen');
const chatScreen = document.getElementById('chat-screen');
const authForm = document.getElementById('auth-form');
const emailInput = document.getElementById('email');
const passwordInput = document.getElementById('password');
const displayNameInput = document.getElementById('display-name');
const authBtn = document.getElementById('auth-btn');
const authError = document.getElementById('auth-error');
const tabLogin = document.getElementById('tab-login');
const tabSignup = document.getElementById('tab-signup');
const messagesEl = document.getElementById('messages');
const messageInput = document.getElementById('message-input');
const sendBtn = document.getElementById('send-btn');
const attachBtn = document.getElementById('attach-btn');
const fileInput = document.getElementById('file-input');
const voiceBtn = document.getElementById('voice-btn');
const logoutBtn = document.getElementById('logout-btn');
const typingStatus = document.getElementById('typing-status');
const recordingOverlay = document.getElementById('recording-overlay');
const partnerNameEl = document.getElementById('partner-name');

let isSignup = false;
let currentUser = null;
let messagesUnsub = null;
let typingUnsub = null;
let typingTimeout = null;

// ========== AUTH TABS ==========
tabLogin.addEventListener('click', () => {
  isSignup = false;
  tabLogin.classList.add('active');
  tabSignup.classList.remove('active');
  displayNameInput.style.display = 'none';
  displayNameInput.required = false;
  authBtn.textContent = 'Log in';
  authError.textContent = '';
});

tabSignup.addEventListener('click', () => {
  isSignup = true;
  tabSignup.classList.add('active');
  tabLogin.classList.remove('active');
  displayNameInput.style.display = 'block';
  displayNameInput.required = false;
  authBtn.textContent = 'Sign up';
  authError.textContent = '';
});

authForm.addEventListener('submit', async (e) => {
  e.preventDefault();
  authError.textContent = '';
  authBtn.disabled = true;
  authBtn.textContent = isSignup ? 'Creating...' : 'Logging in...';

  const email = emailInput.value.trim();
  const password = passwordInput.value;

  try {
    if (isSignup) {
      const name = displayNameInput.value.trim() || email.split('@')[0];

      // 1. Create the account (this is the important part)
      const cred = await createUserWithEmailAndPassword(auth, email, password);

      // 2. Set display name (optional, ignore if fails)
      try {
        await updateProfile(cred.user, { displayName: name });
      } catch (e) {
        console.warn('Could not update profile name', e);
      }

      // 3. Save user doc (optional, ignore if fails)
      try {
        await setDoc(doc(db, 'users', cred.user.uid), {
          email,
          displayName: name,
          createdAt: serverTimestamp()
        });
      } catch (e) {
        console.warn('Could not save user document (check Firestore rules)', e);
      }

      // Success — onAuthStateChanged will switch to chat
    } else {
      await signInWithEmailAndPassword(auth, email, password);
    }
  } catch (err) {
    console.error(err);
    let msg = err.message || 'Something went wrong';

    // Friendlier messages
    if (msg.includes('auth/email-already-in-use')) {
      msg = 'This email is already registered. Try logging in.';
    } else if (msg.includes('auth/weak-password')) {
      msg = 'Password should be at least 6 characters.';
    } else if (msg.includes('auth/invalid-email')) {
      msg = 'Please enter a valid email address.';
    } else if (msg.includes('auth/operation-not-allowed')) {
      msg = 'Email/Password sign-in is not enabled in Firebase. Go to Authentication → Sign-in method → Email/Password → Enable.';
    } else if (msg.includes('auth/invalid-credential') || msg.includes('auth/wrong-password') || msg.includes('auth/user-not-found')) {
      msg = 'Wrong email or password.';
    } else {
      msg = msg.replace('Firebase: ', '').replace(/\(auth\/.*\)/, '').trim();
    }

    authError.textContent = msg;
  } finally {
    authBtn.disabled = false;
    authBtn.textContent = isSignup ? 'Sign up' : 'Log in';
  }
});

logoutBtn.addEventListener('click', () => signOut(auth));

// ========== AUTH STATE ==========
onAuthStateChanged(auth, (user) => {
  if (user) {
    currentUser = user;
    authScreen.classList.add('hidden');
    chatScreen.classList.remove('hidden');
    partnerNameEl.textContent = user.displayName || user.email?.split('@')[0] || 'Chat';
    startChat();
  } else {
    currentUser = null;
    chatScreen.classList.add('hidden');
    authScreen.classList.remove('hidden');
    if (messagesUnsub) messagesUnsub();
    if (typingUnsub) typingUnsub();
  }
});

// ========== CHAT ==========
function startChat() {
  // Ensure chat doc exists
  setDoc(doc(db, 'chats', CHAT_ID), {
    createdAt: serverTimestamp(),
    members: [currentUser.uid]
  }, { merge: true }).catch(e => console.warn('Could not create chat doc', e));

  // Listen to messages
  const q = query(
    collection(db, 'chats', CHAT_ID, 'messages'),
    orderBy('createdAt', 'asc')
  );

  messagesUnsub = onSnapshot(q, (snap) => {
    messagesEl.innerHTML = '';
    snap.forEach((docSnap) => {
      const msg = docSnap.data();
      renderMessage(docSnap.id, msg);
    });
    scrollToBottom();
    markAllAsRead(snap);
  }, (err) => {
    console.error('Messages listener error:', err);
    authError.textContent = 'Cannot load messages. Check Firestore rules.';
  });

  // Typing indicator
  typingUnsub = onSnapshot(doc(db, 'typing', CHAT_ID), (snap) => {
    const data = snap.data();
    if (data && data.uid && data.uid !== currentUser.uid && data.isTyping) {
      typingStatus.textContent = 'typing...';
    } else {
      typingStatus.textContent = '';
    }
  });
}

function renderMessage(id, msg) {
  const isMe = msg.senderId === currentUser.uid;
  const div = document.createElement('div');
  div.className = `message ${isMe ? 'me' : 'them'}`;
  div.dataset.id = id;

  let content = '';
  if (msg.type === 'image' || msg.type === 'video' || msg.type === 'audio') {
    content = `<em style="opacity:0.7">[Media – enable Storage later]</em>`;
  } else {
    content = escapeHtml(msg.text || '');
  }

  const time = msg.createdAt?.toDate
    ? msg.createdAt.toDate().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
    : '';

  const ticks = isMe
    ? `<span class="ticks ${msg.readBy && msg.readBy.length > 1 ? 'read' : ''}">✓✓</span>`
    : '';

  div.innerHTML = `
    <div class="bubble">${content}</div>
    <div class="meta">
      <span>${time}</span>
      ${ticks}
    </div>
  `;

  messagesEl.appendChild(div);
}

function escapeHtml(text) {
  const div = document.createElement('div');
  div.textContent = text;
  return div.innerHTML;
}

function scrollToBottom() {
  messagesEl.scrollTop = messagesEl.scrollHeight;
}

async function markAllAsRead(snap) {
  if (!currentUser) return;
  const batchPromises = [];
  snap.forEach((docSnap) => {
    const msg = docSnap.data();
    if (msg.senderId !== currentUser.uid && (!msg.readBy || !msg.readBy.includes(currentUser.uid))) {
      const ref = doc(db, 'chats', CHAT_ID, 'messages', docSnap.id);
      batchPromises.push(
        updateDoc(ref, {
          readBy: [...(msg.readBy || []), currentUser.uid]
        })
      );
    }
  });
  await Promise.allSettled(batchPromises);
}

// ========== SEND TEXT ==========
sendBtn.addEventListener('click', sendText);
messageInput.addEventListener('keydown', (e) => {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault();
    sendText();
  }
});

async function sendText() {
  const text = messageInput.value.trim();
  if (!text || !currentUser) return;

  messageInput.value = '';
  autoResize();
  setTyping(false);

  try {
    await addDoc(collection(db, 'chats', CHAT_ID, 'messages'), {
      type: 'text',
      text,
      senderId: currentUser.uid,
      senderName: currentUser.displayName || currentUser.email,
      createdAt: serverTimestamp(),
      readBy: [currentUser.uid]
    });
  } catch (err) {
    console.error(err);
    alert('Failed to send message. Check Firestore rules.');
  }
}

// ========== TYPING ==========
messageInput.addEventListener('input', () => {
  autoResize();
  setTyping(true);
  clearTimeout(typingTimeout);
  typingTimeout = setTimeout(() => setTyping(false), 2000);
});

function autoResize() {
  messageInput.style.height = 'auto';
  messageInput.style.height = Math.min(messageInput.scrollHeight, 120) + 'px';
}

async function setTyping(isTyping) {
  if (!currentUser) return;
  try {
    await setDoc(doc(db, 'typing', CHAT_ID), {
      uid: currentUser.uid,
      isTyping,
      updatedAt: serverTimestamp()
    }, { merge: true });
  } catch (e) {}
}

// ========== MEDIA DISABLED (Spark plan) ==========
function showMediaDisabled() {
  alert('Photos, videos and voice notes are currently disabled.\n\nFirebase Storage requires the Blaze plan.\nText chat works on the free plan.');
}

attachBtn.addEventListener('click', showMediaDisabled);
voiceBtn.addEventListener('click', showMediaDisabled);
voiceBtn.addEventListener('mousedown', (e) => e.preventDefault());
voiceBtn.addEventListener('touchstart', (e) => e.preventDefault());

fileInput.style.display = 'none';
