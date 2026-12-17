// IIFE to encapsulate login functionality
(function () {
  // Enable strict mode for better error checking
  "use strict";

  // Hardcoded password for authentication
  var PASSWORD = "1234";
  // Session storage key for authentication state
  var STORAGE_KEY = "dashsense.auth";

  // DOM element references
  var loginView = document.getElementById("loginView");
  var loadingView = document.getElementById("loadingView");
  var loginForm = document.getElementById("loginForm");
  var passwordInput = document.getElementById("passwordInput");
  var loginError = document.getElementById("loginError");
  var passwordToggle = document.getElementById("passwordToggle");

  // Toggle password visibility when button is clicked
  passwordToggle.addEventListener("click", function () {
    var showing = passwordInput.type === "text";
    passwordInput.type = showing ? "password" : "text";
    passwordToggle.setAttribute("aria-label", showing ? "Show password" : "Hide password");
    passwordToggle.title = showing ? "Show password" : "Hide password";
  });

  // Check if user is already authenticated
  function isAuthenticated() {
    try {
      return sessionStorage.getItem(STORAGE_KEY) === "1";
    } catch (e) {
      return false;
    }
  }

  // Show the main application interface
  function showApp() {
    loginView.classList.add("hidden");
    document.body.classList.add("authenticated");
  }

  // Show loading screen during transition
  function showLoading() {
    loginView.classList.add("hidden");
    loadingView.classList.remove("hidden");
  }

  // Finish loading and show the app
  function finishLoading() {
    loadingView.classList.add("hidden");
    showApp();
  }

  // Show login form
  function showLogin() {
    loginView.classList.remove("hidden");
    document.body.classList.remove("authenticated");
    passwordInput.focus();
  }

  // Check authentication status on load and show appropriate view
  if (isAuthenticated()) {
    showApp();
  } else {
    showLogin();
  }

  // Handle login form submission
  loginForm.addEventListener("submit", function (event) {
    event.preventDefault();
    if (passwordInput.value === PASSWORD) {
      try {
        sessionStorage.setItem(STORAGE_KEY, "1");
      } catch (e) { /* storage unavailable */ }
      loginError.classList.add("hidden");
      passwordInput.value = "";
      showLoading();
      window.setTimeout(finishLoading, 900);
    } else {
      loginError.classList.remove("hidden");
      passwordInput.select();
    }
  });
})();
