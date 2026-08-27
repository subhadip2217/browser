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

// Media is disabled while on free Spark plan (Storage requires Blaze)
const MEDIA_ENABLED = false;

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
  authBtn.textContent = 'Log in';
  authError.textContent = '';
});

tabSignup.addEventListener('click', () => {
  isSignup = true;
  tabSignup.classList.add('active');
  tabLogin.classList.remove('active');
  displayNameInput.style.display = 'block';
  authBtn.textContent = 'Sign up';
  authError.textContent = '';
});

authForm.addEventListener('submit', async (e) => {
  e.preventDefault();
  authError.textContent = '';
  authBtn.disabled = true;

  const email = emailInput.value.trim();
  const password = passwordInput.value;

  try {
    if (isSignup) {
      const name = displayNameInput.value.trim() || email.split('@')[0];
      const cred = await createUserWithEmailAndPassword(auth, email, password);
      await updateProfile(cred.user, { displayName: name });
      await setDoc(doc(db, 'users', cred.user.uid), {
        email,
        displayName: name,
        createdAt: serverTimestamp()
      });
    } else {
      await signInWithEmailAndPassword(auth, email, password);
    }
  } catch (err) {
    authError.textContent = err.message.replace('Firebase: ', '');
  } finally {
    authBtn.disabled = false;
  }
});

logoutBtn.addEventListener('click', () => signOut(auth));

// ========== AUTH STATE ==========
onAuthStateChanged(auth, (user) => {
  if (user) {
    currentUser = user;
    authScreen.classList.add('hidden');
    chatScreen.classList.remove('hidden');
    partnerNameEl.textContent = user.displayName || 'Chat';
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
  }, { merge: true });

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
    content = `<em style="opacity:0.7">[Media message – enable Storage later to view]</em>`;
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

  await addDoc(collection(db, 'chats', CHAT_ID, 'messages'), {
    type: 'text',
    text,
    senderId: currentUser.uid,
    senderName: currentUser.displayName || currentUser.email,
    createdAt: serverTimestamp(),
    readBy: [currentUser.uid]
  });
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
  await setDoc(doc(db, 'typing', CHAT_ID), {
    uid: currentUser.uid,
    isTyping,
    updatedAt: serverTimestamp()
  }, { merge: true });
}

// ========== MEDIA DISABLED (Spark plan) ==========
function showMediaDisabled() {
  alert('Photos, videos and voice notes are currently disabled.\n\nFirebase Storage requires the Blaze (pay-as-you-go) plan.\nYou can upgrade later when you want media support.\n\nText chat works perfectly on the free plan.');
}

attachBtn.addEventListener('click', showMediaDisabled);
voiceBtn.addEventListener('click', showMediaDisabled);
voiceBtn.addEventListener('mousedown', (e) => e.preventDefault());
voiceBtn.addEventListener('touchstart', (e) => e.preventDefault());

// Hide file input completely
fileInput.style.display = 'none';
