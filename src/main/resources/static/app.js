// Tab navigation elements
const tabLinks = document.querySelectorAll('.tab-link');
const tabPanels = document.querySelectorAll('.tab-panel');

// Set up tab click handlers
tabLinks.forEach((link) => {
  link.addEventListener('click', () => {
    const target = link.dataset.tab;
    tabLinks.forEach((l) => l.classList.toggle('active', l === link));
    tabPanels.forEach((panel) => {
      panel.classList.toggle('hidden', panel.id !== `${target}View`);
    });
    window.scrollTo(0, 0);
    // Reload trips from session storage when switching to dashboard or analysis
    if (target === 'dashboard' || target === 'analysis') {
      const stored = JSON.parse(sessionStorage.getItem('dashboardTrips') || '[]');
      dashboardTrips.length = 0;
      dashboardTrips.push(...stored);
      if (target === 'dashboard') {
        renderDashboard();
      } else {
        renderAnalysis();
      }
    }
  });
});

// Toast element
const toast = document.getElementById('toast');
let toastTimer = null;

// Disable scroll restoration
if ('scrollRestoration' in history) {
  history.scrollRestoration = 'manual';
}
window.scrollTo(0, 0);

// Trip data is kept only for the current browser session.
const storedTrips = sessionStorage.getItem('dashboardTrips') || '[]';
const dashboardTrips = JSON.parse(storedTrips).map((trip) => ({
  filename: trip.filename,
  time: trip.time,
  summary: String(trip.summary || ''),
  score: validScore(trip.score),
  categories: Object.fromEntries(Object.entries(trip.categories || {}).map(([key, item]) => [
    key,
    { ...item, score: validScore(item && item.score), detail: String(item && item.detail || '') }
  ])),
  videoId: trip.videoId || null
}));
sessionStorage.setItem('dashboardTrips', JSON.stringify(dashboardTrips));
const analysisVideoUrls = new Set();
const analysisLightbox = document.getElementById('analysisLightbox');
const analysisLightboxContent = document.getElementById('analysisLightboxContent');
let activeAnalysisContent = null;

if (analysisLightbox && analysisLightboxContent) {
  analysisLightbox.addEventListener('close', () => {
    if (activeAnalysisContent) {
      activeAnalysisContent.card.appendChild(activeAnalysisContent.content);
      activeAnalysisContent = null;
    }
  });
  analysisLightbox.addEventListener('click', (event) => {
    if (event.target === analysisLightbox) {
      analysisLightbox.close();
    }
  });
  document.getElementById('analysisLightboxClose').addEventListener('click', () => {
    analysisLightbox.close();
  });
}

// Record a trip analysis for the dashboard
function recordDashboardTrip(analysis, filename) {
  try {
    const parsed = parseAnalysis(analysis);
    const newTrip = {
      filename: filename || 'video',
      time: Date.now(),
      summary: parsed.summary,
      score: parsed.score,
      categories: parsed.categories
    };
    dashboardTrips.unshift(newTrip);
    sessionStorage.setItem('dashboardTrips', JSON.stringify(dashboardTrips));
    renderDashboard();
  } catch (error) {
    console.error('Failed to save trip analysis to browser storage:', error);
  }
}

// Render the dashboard with trip statistics
function renderDashboard() {
  const empty = document.getElementById('dashEmpty');
  const stats = document.getElementById('dashStats');
  const catsSection = document.getElementById('dashCatsSection');
  const tripsSection = document.getElementById('dashTripsSection');
  if (!stats && !catsSection && !tripsSection) {
    return;
  }

  const hasTrips = dashboardTrips.length > 0;
  if (empty) {
    empty.classList.toggle('hidden', hasTrips);
  }
  const heroSummary = document.querySelector('.dash-sub');
  if (heroSummary) {
    heroSummary.textContent = "Here's how your driving looks across your recent trips.";
  }
  const scoreRing = document.getElementById('overallScoreRing');
  const scoreValue = document.getElementById('statOverall');
  const scoreText = document.getElementById('overallScoreText');
  if (scoreRing && scoreValue) {
    const scores = dashboardTrips.map((trip) => validScore(trip.score))
      .filter((score) => score !== null);
    const score = scores.length
      ? Math.round(scores.reduce((total, value) => total + value, 0) / scores.length)
      : null;
    scoreValue.textContent = score === null ? '--' : String(score);
    scoreRing.style.setProperty('--score-progress', `${(score || 0) * 3.6}deg`);
    if (scoreText) {
      scoreText.textContent = score === null
        ? 'Not available yet'
        : `${score} / 100 average of ${scores.length} scored analyses`;
    }
  }
  [stats, catsSection, tripsSection].forEach((el) => {
    if (el) {
      el.classList.remove('hidden');
    }
  });

  const tripCount = document.getElementById('statTotal');
  if (tripCount) {
    tripCount.textContent = String(dashboardTrips.length);
  }
  const tripTones = dashboardTrips.map((trip) => {
    const score = validScore(trip.score);
    if (score === null) {
      return null;
    }
    return score >= 80 ? 'safe' : score >= 50 ? 'caution' : 'risky';
  });
  [['statSafe', 'safe'], ['statCaution', 'caution'], ['statRisky', 'risky']].forEach(([id, tone]) => {
    const element = document.getElementById(id);
    if (element) {
      element.textContent = String(tripTones.filter((tripTone) => tripTone === tone).length);
    }
  });

  const categoryList = document.getElementById('dashCategoryList');
  if (categoryList) {
    categoryList.replaceChildren();
    CATEGORY_ORDER.forEach(({ key, label }) => {
      const scores = dashboardTrips
        .map((trip) => validScore(trip.categories && trip.categories[key] && trip.categories[key].score))
        .filter((score) => score !== null);
      const average = scores.length
        ? Math.round(scores.reduce((total, value) => total + value, 0) / scores.length)
        : null;
      const tone = average === null ? 'unknown' : average >= 80 ? 'safe' : average >= 50 ? 'caution' : 'risky';
      const entry = document.createElement('div');
      entry.className = 'dashboard-finding';
      const title = document.createElement('span');
      title.className = 'dashboard-finding-title';
      title.textContent = label;
      const badge = document.createElement('span');
      badge.className = `category-badge ${tone}`;
      badge.textContent = average === null ? '—' : `${average}/100`;
      const bar = document.createElement('span');
      bar.className = 'dashboard-finding-bar';
      const fill = document.createElement('span');
      fill.className = `dashboard-finding-fill ${tone}`;
      fill.style.width = `${average || 0}%`;
      bar.appendChild(fill);
      entry.append(title, bar, badge);
      categoryList.appendChild(entry);
    });
  }

  const tripList = document.getElementById('dashTripList');
  if (tripList) {
    tripList.innerHTML = '';
    if (!hasTrips) {
      tripList.innerHTML = '<div class="trip-row trip-placeholder"><span class="trip-meta"><span class="trip-name">No trips yet</span><span class="trip-sub">Record and analyze a video in the Navigator to see results here.</span></span></div>';
      return;
    }
    dashboardTrips.slice(0, 8).forEach((trip) => {
      const row = document.createElement('div');
      row.className = 'trip-row';

      const meta = document.createElement('span');
      meta.className = 'trip-meta';
      const name = document.createElement('span');
      name.className = 'trip-name';
      name.textContent = trip.filename;
      name.title = trip.filename;
      const sub = document.createElement('span');
      sub.className = 'trip-sub';
      sub.textContent = timeAgo(trip.time);
      meta.append(name, sub);
      if (trip.summary) {
        const summary = document.createElement('span');
        summary.className = 'trip-summary';
        summary.textContent = trip.summary;
        meta.appendChild(summary);
      }

      const badges = document.createElement('span');
      badges.className = 'trip-findings';
      CATEGORY_ORDER.forEach(({ key, label }) => {
        const item = trip.categories && trip.categories[key];
        if (!item) {
          return;
        }
        const badge = document.createElement('span');
        badge.className = `category-badge ${toneClass(item.category)}`;
        const categoryScore = validScore(item.score);
        badge.textContent = `${label}: ${item.category}${categoryScore === null ? '' : ` · ${categoryScore}/100`}`;
        badges.appendChild(badge);
      });
      const score = validScore(trip.score);
      const scoreBadge = document.createElement('span');
      scoreBadge.className = 'category-badge trip-overall-score';
      scoreBadge.textContent = score === null ? 'Score unavailable' : `${score}/100 overall`;
      badges.appendChild(scoreBadge);
      row.append(meta, badges);
      tripList.appendChild(row);
    });
  }
}

// Format timestamp as relative time (e.g., "5 min ago")
function timeAgo(timestamp) {
  const seconds = Math.max(0, Math.floor((Date.now() - timestamp) / 1000));
  if (seconds < 60) {
    return 'just now';
  }
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) {
    return `${minutes} min ago`;
  }
  const hours = Math.floor(minutes / 60);
  if (hours < 24) {
    return `${hours} hr ago`;
  }
  const days = Math.floor(hours / 24);
  return `${days} day${days === 1 ? '' : 's'} ago`;
}

function validScore(value) {
  const score = Number(value);
  return value !== null && value !== undefined && value !== ''
    && Number.isInteger(score) && score >= 0 && score <= 100
    ? score
    : null;
}

// Initial dashboard render
renderDashboard();

// Render the analysis tab with detailed trip results
function renderAnalysis() {
  const empty = document.getElementById('analysisEmpty');
  const list = document.getElementById('analysisList');
  const count = document.getElementById('analysisCount');
  if (!empty || !list) {
    return;
  }
  if (analysisLightbox && analysisLightbox.open) {
    analysisLightbox.close();
  }

  const hasTrips = dashboardTrips.length > 0;
  empty.classList.toggle('hidden', hasTrips);
  if (count) {
    count.textContent = `${dashboardTrips.length} ${dashboardTrips.length === 1 ? 'trip' : 'trips'}`;
  }

  analysisVideoUrls.forEach((url) => URL.revokeObjectURL(url));
  analysisVideoUrls.clear();

  if (!hasTrips) {
    list.innerHTML = '';
    return;
  }

  list.innerHTML = '';
  dashboardTrips.forEach((trip) => {
    const card = document.createElement('details');
    card.className = 'analysis-trip-card';

    const header = document.createElement('summary');
    header.className = 'analysis-trip-header';

    const meta = document.createElement('div');
    meta.className = 'analysis-trip-meta';
    const name = document.createElement('span');
    name.className = 'analysis-trip-name';
    name.textContent = trip.filename;
    const sub = document.createElement('span');
    sub.className = 'analysis-trip-date';
    sub.textContent = new Date(trip.time).toLocaleString();
    meta.append(name, sub);
    const tripScore = validScore(trip.score);
    const score = document.createElement('span');
    score.className = 'analysis-trip-score';
    score.textContent = tripScore === null
      ? 'Overall Gemini score: Not available'
      : `Overall Gemini score: ${tripScore}/100`;

    header.append(meta, score);
    if (trip.summary) {
      const preview = document.createElement('span');
      preview.className = 'analysis-trip-preview';
      preview.textContent = trip.summary;
      header.appendChild(preview);
    }
    const openLabel = document.createElement('span');
    openLabel.className = 'analysis-trip-open';
    openLabel.textContent = 'View details';
    openLabel.setAttribute('aria-hidden', 'true');
    header.appendChild(openLabel);
    card.appendChild(header);

    const detailsContent = document.createElement('div');
    detailsContent.className = 'analysis-trip-content';
    if (trip.summary) {
      const summary = document.createElement('p');
      summary.className = 'analysis-trip-summary';
      summary.textContent = trip.summary;
      detailsContent.appendChild(summary);
    }

    const videoSection = document.createElement('div');
    videoSection.className = 'analysis-video-wrap';
    if (trip.videoId && window.DashboardVideoStore) {
      const status = document.createElement('p');
      status.className = 'analysis-video-status';
      status.textContent = 'Loading recording…';
      videoSection.appendChild(status);
      window.DashboardVideoStore.get(trip.videoId).then((blob) => {
        if (!videoSection.isConnected) {
          return;
        }
        if (!blob) {
          status.textContent = 'This recording is no longer available in this browser.';
          return;
        }
        const url = URL.createObjectURL(blob);
        analysisVideoUrls.add(url);
        const player = document.createElement('video');
        player.className = 'analysis-video';
        player.controls = true;
        player.preload = 'metadata';
        player.playsInline = true;
        player.setAttribute('aria-label', `Video recording: ${trip.filename}`);
        player.src = url;
        status.remove();
        videoSection.appendChild(player);
      }).catch((error) => {
        if (videoSection.isConnected) {
          status.textContent = 'Could not load this recording.';
        }
        console.error('Failed to load recorded video:', error);
      });
    } else {
      const status = document.createElement('p');
      status.className = 'analysis-video-status';
      status.textContent = 'No playback video is available for this trip.';
      videoSection.appendChild(status);
    }
    detailsContent.appendChild(videoSection);

    const categoryGrid = document.createElement('div');
    categoryGrid.className = 'analysis-category-grid';
    CATEGORY_ORDER.forEach(({ key, label }) => {
      const item = trip.categories[key];
      if (!item) {
        return;
      }

      const categoryCard = document.createElement('section');
      categoryCard.className = `analysis-category-card ${toneClass(item.category)}`;
      const title = document.createElement('h3');
      title.textContent = label;
      const category = document.createElement('span');
      category.className = `category-badge ${toneClass(item.category)}`;
      category.textContent = item.category;
      const detail = document.createElement('p');
      detail.textContent = item.detail || 'No additional detail provided.';
      if (validScore(item.score) !== null) {
        const score = document.createElement('span');
        score.className = 'analysis-category-score';
        score.textContent = `${item.score}/100`;
        categoryCard.append(title, category, score, detail);
      } else {
        categoryCard.append(title, category, detail);
      }
      categoryGrid.appendChild(categoryCard);
    });
    detailsContent.appendChild(categoryGrid);
    card.appendChild(detailsContent);
    header.addEventListener('click', (event) => {
      event.preventDefault();
      if (!analysisLightbox || !analysisLightboxContent) {
        return;
      }
      activeAnalysisContent = { card, content: detailsContent };
      analysisLightboxContent.replaceChildren(detailsContent);
      analysisLightbox.showModal();
    });
    list.appendChild(card);
  });

  const placeholders = (3 - (dashboardTrips.length % 3)) % 3;
  for (let index = 0; index < placeholders; index += 1) {
    const placeholder = document.createElement('div');
    placeholder.className = 'analysis-trip-card analysis-trip-placeholder';
    placeholder.textContent = 'More trips will appear here';
    list.appendChild(placeholder);
  }
}

// Show toast notification message
function showToast(message, isError = true) {
  toast.textContent = message;
  toast.style.borderColor = isError ? 'rgba(251, 113, 133, 0.55)' : 'rgba(52, 211, 153, 0.55)';
  toast.classList.remove('hidden');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toast.classList.add('hidden'), 4200);
}

// Dashboard weather powered by Open-Meteo's public geocoding and forecast APIs.
const weatherSearchForm = document.getElementById('weatherSearch');
const weatherLocationInput = document.getElementById('weatherLocation');
const weatherUseLocationButton = document.getElementById('weatherUseLocation');
const weatherStatus = document.getElementById('weatherStatus');
const weatherContent = document.getElementById('weatherContent');

function weatherCode(code) {
  if (code === 0) return { label: 'Clear sky', icon: '☀️' };
  if (code <= 3) return { label: 'Partly cloudy', icon: '⛅' };
  if (code <= 48) return { label: 'Foggy', icon: '🌫️' };
  if (code <= 57) return { label: 'Drizzle', icon: '🌦️' };
  if (code <= 67) return { label: 'Rain', icon: '🌧️' };
  if (code <= 77) return { label: 'Snow', icon: '🌨️' };
  if (code <= 82) return { label: 'Rain showers', icon: '🌦️' };
  if (code <= 86) return { label: 'Snow showers', icon: '🌨️' };
  return { label: 'Thunderstorm', icon: '⛈️' };
}

function setWeatherLoading(message) {
  weatherStatus.textContent = message;
  weatherStatus.classList.remove('hidden');
  weatherContent.classList.add('hidden');
}

async function loadWeather(latitude, longitude, locationName) {
  if (!weatherStatus || !weatherContent) return;
  setWeatherLoading(`Loading weather for ${locationName}…`);
  try {
    const params = new URLSearchParams({
      latitude: String(latitude),
      longitude: String(longitude),
      current: 'temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m',
      temperature_unit: 'fahrenheit',
      wind_speed_unit: 'mph',
      precipitation_unit: 'inch',
      timezone: 'auto'
    });
    const response = await fetch(`https://api.open-meteo.com/v1/forecast?${params}`);
    if (!response.ok) throw new Error('Weather service returned an error.');
    const data = await response.json();
    const current = data.current;
    if (!current) throw new Error('No current weather data is available.');

    const conditions = weatherCode(Number(current.weather_code));
    document.getElementById('weatherLocationName').textContent = locationName;
    document.getElementById('weatherCondition').textContent = conditions.label;
    document.getElementById('weatherIcon').textContent = conditions.icon;
    document.getElementById('weatherTemperature').textContent =
      `${Math.round(current.temperature_2m)}°`;
    document.getElementById('weatherFeelsLike').textContent =
      `Feels like ${Math.round(current.apparent_temperature)}°`;
    document.getElementById('weatherHumidity').textContent =
      `${Math.round(current.relative_humidity_2m)}%`;
    document.getElementById('weatherWind').textContent =
      `${Math.round(current.wind_speed_10m)} mph`;
    document.getElementById('weatherPrecipitation').textContent =
      `${Number(current.precipitation).toFixed(2)} in`;

    weatherStatus.classList.add('hidden');
    weatherContent.classList.remove('hidden');
  } catch (error) {
    console.error('Failed to load weather:', error);
    weatherStatus.textContent = 'Weather is unavailable right now. Try another location.';
    weatherStatus.classList.remove('hidden');
  }
}

async function searchWeatherLocation(query) {
  const normalized = query.trim();
  if (!normalized) {
    weatherStatus.textContent = 'Enter a city or location to search.';
    return;
  }
  setWeatherLoading(`Searching for ${normalized}…`);
  try {
    const params = new URLSearchParams({ name: normalized, count: '1', language: 'en', format: 'json' });
    const response = await fetch(`https://geocoding-api.open-meteo.com/v1/search?${params}`);
    if (!response.ok) throw new Error('Location search returned an error.');
    const data = await response.json();
    if (!data.results || data.results.length === 0) {
      throw new Error('Location not found.');
    }
    const location = data.results[0];
    const parts = [location.name, location.admin1, location.country]
      .filter((value, index, values) => value && values.indexOf(value) === index);
    await loadWeather(location.latitude, location.longitude, parts.join(', '));
  } catch (error) {
    console.error('Failed to search location:', error);
    weatherStatus.textContent = error.message === 'Location not found.'
      ? 'Location not found. Try a city name or ZIP code.'
      : 'Location search is unavailable right now.';
    weatherStatus.classList.remove('hidden');
  }
}

function useCurrentWeatherLocation() {
  if (!navigator.geolocation) {
    weatherStatus.textContent = 'This browser does not support location services.';
    return;
  }
  setWeatherLoading('Getting your current location…');
  navigator.geolocation.getCurrentPosition(
    (position) => {
      loadWeather(
        position.coords.latitude,
        position.coords.longitude,
        'Your current location'
      );
    },
    (error) => {
      const message = error.code === 1
        ? 'Location permission was denied. Search for a location instead.'
        : 'Could not determine your location. Try searching for a city.';
      weatherStatus.textContent = message;
      weatherStatus.classList.remove('hidden');
    },
    { enableHighAccuracy: false, timeout: 10000, maximumAge: 300000 }
  );
}

if (weatherSearchForm && weatherLocationInput) {
  weatherSearchForm.addEventListener('submit', (event) => {
    event.preventDefault();
    searchWeatherLocation(weatherLocationInput.value);
  });
}

if (weatherUseLocationButton) {
  weatherUseLocationButton.addEventListener('click', useCurrentWeatherLocation);
}
