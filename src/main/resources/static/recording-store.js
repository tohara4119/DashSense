(function () {
  const DATABASE_NAME = 'dashsense-recordings';
  const STORE_NAME = 'videos';
  const DATABASE_VERSION = 1;
  const SESSION_KEY = 'dashsense.session';
  const SESSION_CHANNEL = 'dashsense-session';

  const sessionChannel = 'BroadcastChannel' in window
    ? new BroadcastChannel(SESSION_CHANNEL)
    : null;
  if (sessionChannel) {
    sessionChannel.addEventListener('message', (event) => {
      if (event.data === 'probe') {
        sessionChannel.postMessage('active');
      }
    });
  }

  function hasOtherOpenTab() {
    if (!sessionChannel) {
      return Promise.resolve(true);
    }

    return new Promise((resolve) => {
      let foundTab = false;
      const onMessage = (event) => {
        if (event.data === 'active') {
          foundTab = true;
        }
      };
      sessionChannel.addEventListener('message', onMessage);
      sessionChannel.postMessage('probe');
      window.setTimeout(() => {
        sessionChannel.removeEventListener('message', onMessage);
        resolve(foundTab);
      }, 150);
    });
  }

  async function startSession() {
    let newSession = false;
    try {
      const navigationEntries = window.performance && window.performance.getEntriesByType
        ? window.performance.getEntriesByType('navigation')
        : [];
      const isReload = navigationEntries.length > 0 && navigationEntries[0].type === 'reload';
      newSession = sessionStorage.getItem(SESSION_KEY) !== '1' || (Boolean(window.opener) && !isReload);
      if (newSession) {
        sessionStorage.removeItem('dashboardTrips');
        sessionStorage.removeItem('dashsense.auth');
      }
      localStorage.removeItem('dashboardTrips');
    } catch (error) {
      console.error('Could not initialize browser-session storage:', error);
      newSession = true;
    }

    if (!newSession || !window.indexedDB) {
      if (newSession) {
        sessionStorage.setItem(SESSION_KEY, '1');
      }
      return Promise.resolve();
    }

    if (!await hasOtherOpenTab()) {
      await new Promise((resolve, reject) => {
        const request = window.indexedDB.deleteDatabase(DATABASE_NAME);
        request.onsuccess = () => resolve();
        request.onerror = () => reject(request.error || new Error('Could not clear previous recorded videos.'));
        request.onblocked = () => reject(new Error('Could not clear previous recorded videos because another tab is using them.'));
      });
    }
    sessionStorage.setItem(SESSION_KEY, '1');
  }

  let sessionError = null;
  const sessionReady = startSession().catch((error) => {
    sessionError = error;
    console.error('Could not clear data from the previous browser session:', error);
  });

  async function openDatabase() {
    await sessionReady;
    if (sessionError) {
      throw sessionError;
    }
    if (!window.indexedDB) {
      return Promise.reject(new Error('This browser does not support local video storage.'));
    }

    return new Promise((resolve, reject) => {
      const request = window.indexedDB.open(DATABASE_NAME, DATABASE_VERSION);
      request.onupgradeneeded = () => {
        const database = request.result;
        if (!database.objectStoreNames.contains(STORE_NAME)) {
          database.createObjectStore(STORE_NAME, { keyPath: 'id' });
        }
      };
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error || new Error('Could not open local video storage.'));
      request.onblocked = () => reject(new Error('Could not open local video storage because another tab is using it.'));
    });
  }

  async function save(id, blob) {
    const database = await openDatabase();
    return new Promise((resolve, reject) => {
      const transaction = database.transaction(STORE_NAME, 'readwrite');
      transaction.objectStore(STORE_NAME).put({ id, blob });
      transaction.oncomplete = () => {
        database.close();
        resolve();
      };
      transaction.onerror = () => {
        database.close();
        reject(transaction.error || new Error('Could not save the recorded video.'));
      };
      transaction.onabort = () => {
        database.close();
        reject(transaction.error || new Error('Saving the recorded video was aborted.'));
      };
    });
  }

  async function get(id) {
    const database = await openDatabase();
    return new Promise((resolve, reject) => {
      const transaction = database.transaction(STORE_NAME, 'readonly');
      const request = transaction.objectStore(STORE_NAME).get(id);
      request.onsuccess = () => {
        database.close();
        resolve(request.result ? request.result.blob : null);
      };
      request.onerror = () => {
        database.close();
        reject(request.error || new Error('Could not load the recorded video.'));
      };
    });
  }

  window.DashboardVideoStore = { save, get };
})();
