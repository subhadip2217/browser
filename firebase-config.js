// Import the functions you need from the SDKs you need
import { initializeApp } from "firebase/app";
import { getAnalytics } from "firebase/analytics";
// TODO: Add SDKs for Firebase products that you want to use
// https://firebase.google.com/docs/web/setup#available-libraries

// Your web app's Firebase configuration
// For Firebase JS SDK v7.20.0 and later, measurementId is optional
const firebaseConfig = {
  apiKey: "AIzaSyBAlugtg9xZHR8IaE0oIbgeXS0FBMIybME",
  authDomain: "chatty-e0787.firebaseapp.com",
  projectId: "chatty-e0787",
  storageBucket: "chatty-e0787.firebasestorage.app",
  messagingSenderId: "453132528762",
  appId: "1:453132528762:web:10fafb4bb8b57fff301fc3",
  measurementId: "G-F6ZMHVJF30"
};

// Initialize Firebase
const app = initializeApp(firebaseConfig);
const analytics = getAnalytics(app);
