// Category order for display in analysis results
const CATEGORY_ORDER = [
  { key: 'turning', label: 'Turning' },
  { key: 'acceleration', label: 'Acceleration' },
  { key: 'braking', label: 'Braking' },
  { key: 'following_distance', label: 'Following Distance' }
];

// Parse the analysis text from Gemini into structured categories
function parseAnalysis(text) {
  const raw = String(text || '');
  const lines = raw.split(/\r?\n/);
  const categories = {};
  const summaryParts = [];
  let score = null;
  let currentKey = null;
  let sawCategory = false;

  for (const rawLine of lines) {
    const line = cleanLine(rawLine);
    if (!line) {
      continue;
    }

    const overallMatch = line.match(/^(?:overall[_\s-]*score|overall[_\s-]*rating)\s*[:\-]\s*(\d{1,3})(?:\s*\/\s*100|\s*%)?/i);
    if (overallMatch) {
      const parsedScore = Number(overallMatch[1]);
      score = parsedScore <= 100 ? parsedScore : null;
      currentKey = null;
      continue;
    }

    // Try multiple patterns: with colon, with dash, or just the keyword
    let match = line.match(/^(summary|turning|acceleration|braking|following[\s_-]*distance)\s*[:\-–—]\s*(.*)$/i);
    if (!match) {
      match = line.match(/^(summary|turning|acceleration|braking|following[\s_-]*distance)\s+(.*)$/i);
    }
    
    if (match) {
      let key = normalizeKey(match[1]);
      if (key === 'followingdistance') {
        key = 'following_distance';
      }
      const rest = match[2].trim();
      if (key === 'summary') {
        if (rest) {
          summaryParts.push(rest);
        }
        currentKey = null;
        continue;
      }

      sawCategory = true;
      const parsed = extractCategory(rest);
      categories[key] = { category: parsed.category, score: parsed.score, detail: parsed.detail };
      currentKey = key;
      continue;
    }

    if (currentKey && categories[currentKey]) {
      categories[currentKey].detail = `${categories[currentKey].detail} ${line}`.trim();
    } else {
      summaryParts.push(line);
    }
  }

  let summary = summaryParts.join(' ').replace(/\s+/g, ' ').trim();
  if (!summary && sawCategory) {
    summary = 'Gemini completed the categorized driving-behavior assessment.';
  }
  if (!summary && !sawCategory) {
    summary = raw.trim();
  }

  if (score === null) {
    const categoryScores = Object.values(categories)
      .filter((category) => category.category !== 'Cannot Assess' && category.score !== null)
      .map((category) => category.score);
    if (categoryScores.length) {
      score = Math.round(categoryScores.reduce((total, value) => total + value, 0) / categoryScores.length);
    }
  }

  return { summary, score, categories, raw };
}

// Clean a line by removing markdown formatting and leading bullets
function cleanLine(line) {
  return String(line || '')
    .replace(/^\s*[-*•>#]+\s*/, '')
    .replace(/\*\*/g, '')
    .replace(/`/g, '')
    .trim();
}

// Normalize a key to lowercase with underscores
function normalizeKey(value) {
  return String(value || '')
    .toLowerCase()
    .replace(/[\s-]+/g, '_');
}

// Extract category and detail from a line of text
function extractCategory(rest) {
  const match = String(rest || '').match(/^(cannot assess|not assessable|not applicable|n\/a|unknown|safe|caution|risky)\b\s*[-–—:,.]?\s*(.*)$/i);
  if (!match) {
    return { category: 'Unknown', score: null, detail: String(rest || '').trim() };
  }
  let detail = match[2].trim();
  const scoreMatch = detail.match(/^(?:\|\s*)?(?:score\s*[:=]\s*)?(\d{1,3})\s*(?:\/\s*100|%)\s*(?:[-–—:|]\s*)?(.*)$/i);
  const score = scoreMatch && Number(scoreMatch[1]) <= 100 ? Number(scoreMatch[1]) : null;
  if (scoreMatch) {
    detail = scoreMatch[2].trim();
  } else {
    detail = detail.replace(/^(?:\|\s*)?(?:score\s*[:=]\s*)?N\/A\s*(?:[-–—:|]\s*)?/i, '').trim();
  }
  return {
    category: normalizeCategory(match[1]),
    score,
    detail
  };
}

// Normalize category text to standard values (Safe, Caution, Risky, Cannot Assess)
function normalizeCategory(value) {
  const normalized = String(value || '').toLowerCase();
  if (normalized.includes('cannot') || normalized.includes('not ') || normalized.includes('n/a') || normalized.includes('assess')) {
    return 'Cannot Assess';
  }
  if (normalized.includes('risk') || normalized.includes('unsafe') || normalized.includes('danger') || normalized.includes('aggressive')) {
    return 'Risky';
  }
  if (normalized.includes('caution') || normalized.includes('moderate') || normalized.includes('warning') || normalized.includes('attention')) {
    return 'Caution';
  }
  if (normalized.includes('safe') || normalized.includes('smooth') || normalized.includes('controlled') || normalized.includes('good')) {
    return 'Safe';
  }
  return 'Unknown';
}

// Get CSS class name based on category tone
function toneClass(category) {
  const normalized = String(category || '').toLowerCase();
  if (normalized.includes('safe')) {
    return 'safe';
  }
  if (normalized.includes('caution')) {
    return 'caution';
  }
  if (normalized.includes('risk')) {
    return 'risky';
  }
  return 'unknown';
}

// Render the complete analysis result to the DOM
function renderResult(analysis, filename) {
  const resultCard = document.getElementById('resultCard');
  const resultFile = document.getElementById('resultFile');
  const summaryText = document.getElementById('summaryText');
  const categoryGrid = document.getElementById('categoryGrid');
  const rawText = document.getElementById('rawText');
  if (!resultCard || !summaryText || !categoryGrid || !rawText) {
    return;
  }

  const infoCard = document.getElementById('infoCard');
  const previewCard = document.getElementById('previewCard');
  if (infoCard) {
    infoCard.classList.add('hidden');
  }
  if (previewCard) {
    previewCard.classList.add('hidden');
  }

  const parsed = parseAnalysis(analysis);
  summaryText.textContent = parsed.summary || 'No summary returned.';
  rawText.textContent = parsed.raw;
  if (resultFile) {
    resultFile.textContent = filename || '';
  }

  const hasCategories = CATEGORY_ORDER.some(({ key }) => parsed.categories[key]);
  if (!hasCategories) {
    categoryGrid.innerHTML = '<p class="category-detail">No structured categories were returned. See the raw response below.</p>';
    resultCard.classList.remove('hidden');
    resultCard.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    return;
  }

  categoryGrid.innerHTML = '';
  CATEGORY_ORDER.forEach(({ key, label }) => {
    const item = parsed.categories[key];
    const tone = item ? toneClass(item.category) : 'unknown';
    const card = document.createElement('article');
    card.className = `category-card ${tone}`;

    const title = document.createElement('h3');
    title.className = 'category-title';
    title.textContent = label;

    const badge = document.createElement('span');
    badge.className = `category-badge ${tone}`;
    badge.textContent = item ? item.category : 'Not reported';

    const detail = document.createElement('p');
    detail.className = 'category-detail';
    detail.textContent = item && item.detail ? item.detail : 'No detail returned.';

    card.append(title, badge, detail);
    categoryGrid.appendChild(card);
  });

  resultCard.classList.remove('hidden');
  resultCard.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
}
