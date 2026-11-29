// Couchmate IPTV 1.3.0 – standalone plugin, built by build.py from views.mjs and core.js.
var PLUGIN_VERSION = "1.3.0";

// ---- views.mjs
// The IPTV plugin's views, built from Couchmate's building blocks (see PLUGINS.md → Views).
// The apps only draw these; everything about how Live TV, Movies and Series look is decided here.

/** The groups column on the left (only when there is more than one group). */
function groupsColumn(t, groups, onSelect) {
  return {
    type: 'column', width: 250, height: 'fill', background: 'panel', radius: 12, padding: 8,
    children: [
      { type: 'text', text: t('Groups'), style: 'label', padding: [10, 6, 10, 8] },
      {
        type: 'list', id: 'groups', items: groups, focus: 'row', itemHeight: 46,
        selected: '{{state.group}}', onClick: onSelect,
        item: { type: 'text', text: '{{item.title}}', style: 'body', maxLines: 1 },
      },
    ],
  };
}

/** One channel in a list: number, logo, name, what is on now and its progress. */
const channelRow = {
  type: 'row', align: 'center', children: [
    { type: 'text', text: '{{item.number}}', style: 'dim', width: 48 },
    { type: 'image', src: '{{item.image}}', fallback: '{{item.title}}', fit: 'contain', width: 64, height: 38 },
    { type: 'spacer', width: 14 },
    {
      type: 'column', weight: 1, children: [
        {
          type: 'row', align: 'center', children: [
            { type: 'text', text: '{{item.title}}', style: 'bodyStrong', maxLines: 1 },
            { type: 'text', text: '  ★', color: 'gold', size: 14, when: '{{item.$favorite}}' },
            { type: 'text', text: '  ▶', size: 13, when: '{{item.$playing}}' },
          ],
        },
        {
          type: 'column', when: '{{item.$now}}', children: [
            {
              type: 'row', children: [
                { type: 'time', value: '{{item.$now.start}}', style: 'caption' },
                { type: 'text', text: '  {{item.$now.title}}', style: 'caption', maxLines: 1 },
              ],
            },
            { type: 'spacer', height: 4 },
            { type: 'progress', start: '{{item.$now.start}}', end: '{{item.$now.end}}', color: 'textSoft', track: 'trackSoft' },
          ],
        },
      ],
    },
  ],
};

/** One programme in a channel's guide. */
const guideRow = {
  type: 'row', align: 'center', children: [
    {
      type: 'column', width: 70, children: [
        { type: 'time', value: '{{item.start}}', style: 'bodyStrong' },
        { type: 'row', children: [{ type: 'text', text: '– ', style: 'faint', size: 12 }, { type: 'time', value: '{{item.end}}', style: 'faint', size: 12 }] },
      ],
    },
    {
      type: 'column', weight: 1, children: [
        {
          type: 'row', align: 'center', children: [
            { type: 'badge', text: '{{view.onNow}}', color: 'live', when: '{{item.$live}}', padding: [0, 0, 8, 0] },
            { type: 'badge', text: '● REC', color: 'live', when: '{{item.recording}}', padding: [0, 0, 8, 0] },
            { type: 'text', text: '{{item.title}}', style: 'bodyStrong', size: 15, maxLines: 1 },
          ],
        },
        { type: 'progress', start: '{{item.start}}', end: '{{item.end}}', when: '{{item.$live}}', padding: [0, 6, 0, 0] },
        { type: 'text', text: '{{item.$reminder}}', color: 'gold', size: 12, maxLines: 1, when: '{{item.$reminder}}', unless: '{{item.$live}}' },
        { type: 'text', text: '{{item.description}}', style: 'dim', size: 12, maxLines: 1, unless: ['{{item.$live}}', '{{item.$reminder}}'] },
      ],
    },
    { type: 'icon', name: 'bell', size: 20, color: 'gold', when: '{{item.$reminder}}', unless: '{{item.$live}}' },
    { type: 'icon', name: 'bell', size: 20, color: 'faint', unless: ['{{item.$live}}', '{{item.$reminder}}'] },
  ],
};

/**
 * The channel's schedule on the right; OK on a programme on now plays, on a coming one sets a reminder. With
 * recordings set up, holding OK on a programme records it (or cancels the recording).
 */
function guideColumn(t, dvr) {
  return {
    type: 'column', weight: 1, height: 'fill', background: 'panel', radius: 12, padding: [22, 22, 14, 16], when: '{{state.channel}}',
    children: [
      {
        type: 'row', align: 'center', children: [
          { type: 'image', src: '{{state.channel.image}}', fallback: '{{state.channel.title}}', fit: 'contain', width: 120, height: 68, radius: 8 },
          { type: 'spacer', width: 16 },
          {
            type: 'column', weight: 1, children: [
              { type: 'row', align: 'center', children: [{ type: 'text', text: '{{state.channel.number}}  ', style: 'dim', size: 16 }, { type: 'badge', text: 'LIVE', color: 'live' }] },
              { type: 'text', text: '{{state.channel.title}}', style: 'headline', maxLines: 2 },
            ],
          },
        ],
      },
      { type: 'spacer', height: 14 },
      {
        type: 'list', id: 'guide', weight: 1, focus: 'row', itemHeight: 64,
        data: { name: 'guide', params: { id: '{{state.channel.id}}' }, delay: 350 },
        channel: '{{state.channel}}', sectionBy: 'day',
        empty: t('No programme information'),
        onClick: { if: '{{item.$live}}', then: { play: '{{state.channel}}' }, else: { remind: { channel: '{{state.channel}}', program: '{{item}}' } } },
        onLongClick: dvr ? { open: 'record', params: { channel: '{{state.channel.id}}', start: '{{item.start}}', end: '{{item.end}}' } } : undefined,
        item: guideRow,
      },
      { type: 'spacer', height: 8 },
      { type: 'text', text: dvr ? t('→  guide   ·   OK on a programme  –  reminder   ·   Hold OK  –  record') : t('→  guide   ·   OK on a programme  –  reminder'), style: 'faint', size: 13 },
      { type: 'text', text: t('OK on a channel  –  play   ·   Hold OK  –  favorite'), style: 'faint', size: 13 },
    ],
  };
}

/** Live TV: groups │ channels with what is on now │ the focused channel's guide. */
function liveView(t, groups, { dvr = false } = {}) {
  const first = groups[0] || null;
  return {
    type: 'row', gap: 14,
    state: { group: first?.id || null, groupTitle: first?.title || '', channel: null },
    view: { onNow: t('ON NOW') },
    children: [
      groups.length > 1 && groupsColumn(t, groups, { set: { group: '{{item.id}}', groupTitle: '{{item.title}}' } }),
      {
        type: 'column', weight: 1.3, height: 'fill', background: 'panel', radius: 12, padding: 8,
        data: { name: 'group', params: { menu: 'live', group: '{{state.group}}' } },
        loading: t('Loading channels…'),
        children: [
          {
            type: 'row', padding: [10, 6, 10, 8], children: [
              { type: 'text', text: '{{state.groupTitle}}', style: 'label' },
              { type: 'text', text: t('  ·  {n} channels', { n: '{{item.items.length}}' }), style: 'label' },
            ],
          },
          {
            type: 'list', id: 'channels', weight: 1, items: '{{item.items}}', focus: 'row', itemHeight: 64,
            initial: '{{state.channel.id}}',
            enrich: { name: 'epg', as: 'programs', refresh: 180 },
            onFocus: { set: { channel: '{{item}}' } },
            onClick: { play: '{{item}}', subtitle: '{{state.groupTitle}}' },
            onLongClick: { favorite: '{{item}}' },
            item: channelRow,
          },
        ],
      },
      guideColumn(t, dvr),
    ].filter(Boolean),
  };
}

/** The info panel above the posters: backdrop, poster, title, facts and description of the item at [path]. */
function hero(path) {
  const v = (field) => `{{${path}.${field}}}`;
  return {
    type: 'box', height: 200, width: 'fill', background: 'panel', radius: 12, when: `{{${path}}}`, children: [
      { type: 'image', src: `{{${path}.backdrop || ${path}.image}}`, fit: 'cover', align: 'centerEnd', width: '65%', height: 'fill', opacity: 0.55 },
      { type: 'box', width: 'fill', height: 'fill', background: 'heroFade' },
      {
        type: 'row', padding: 20, height: 'fill', children: [
          { type: 'image', src: v('image'), fallback: v('title'), fit: 'cover', aspect: 0.6667, height: 'fill', radius: 8 },
          { type: 'spacer', width: 24 },
          {
            type: 'column', weight: 1, padding: [0, 6, 0, 0], children: [
              { type: 'text', text: v('title'), style: 'title', maxLines: 2 },
              { type: 'spacer', height: 6 },
              { type: 'text', join: [v('year'), v('genre'), `★ ${v('rating')}`], color: 'gold', size: 15 },
              { type: 'spacer', height: 12 },
              { type: 'text', text: v('description'), style: 'dim', size: 15, maxLines: 4 },
            ],
          },
        ],
      },
    ],
  };
}

/** Movies or Series: groups │ an info panel and a grid of posters. */
function postersView(t, menu, groups) {
  const first = groups[0] || null;
  const opens = menu === 'series';
  return {
    type: 'row', gap: 14,
    state: { group: first?.id || null, focused: null },
    children: [
      groups.length > 1 && groupsColumn(t, groups, { set: { group: '{{item.id}}', focused: null } }),
      {
        type: 'column', weight: 1, height: 'fill',
        data: { name: 'group', params: { menu, group: '{{state.group}}' } },
        children: [
          hero('state.focused'),
          { type: 'text', text: t('Hold OK to add to favorites'), style: 'faint', size: 13, padding: [6, 10, 0, 0] },
          {
            type: 'grid', id: 'posters', weight: 1, items: '{{item.items}}', minWidth: 92, gap: 18, focus: 'poster', aspect: 0.6667, padding: [6, 12, 6, 24],
            label: '{{item.title}}',
            onFocus: { set: { focused: '{{item}}' } },
            // Series open their episodes, films their info page (play, continue, start over).
            onClick: opens ? { open: 'show', params: { id: '{{item.id}}' } } : { open: 'film', params: { id: '{{item.id}}' } },
            onLongClick: { favorite: '{{item}}' },
            item: {
              type: 'box', children: [
                { type: 'image', src: '{{item.image}}', fallback: '{{item.title}}', fit: 'cover', width: 'fill', height: 'fill', radius: 8 },
                { type: 'badge', text: '★', color: 'dark', textColor: 'gold', align: 'topStart', padding: 6, when: '{{item.$favorite}}' },
                { type: 'badge', text: t('{n} NEW', { n: '{{item.$newCount}}' }), color: 'accent', align: 'topEnd', padding: 6, when: '{{item.$newCount}}' },
              ],
            },
          },
        ],
      },
    ].filter(Boolean),
  };
}

/**
 * A series: info panel, favourite button, seasons and the season's episodes (seen ones ticked, a started one
 * with how far and "continue"). It opens on the season and episode to carry on with (info.start).
 */
function seriesView(t, info, item) {
  const seasons = info.seasons.filter((s) => s.items.length);
  const start = seasons.find((s) => s.id === info.start?.season) || seasons[0];
  return {
    type: 'column',
    state: { season: start?.id || null, episodes: start?.items || [] },
    children: [
      hero('view.item'),
      { type: 'spacer', height: 14 },
      {
        type: 'row', gap: 6, align: 'center', children: [
          { type: 'button', text: t('☆ Add to favorites'), onClick: { favorite: '{{view.item}}' }, unless: '{{view.item.$favorite}}' },
          { type: 'button', text: t('★ Favorite'), selected: true, onClick: { favorite: '{{view.item}}' }, when: '{{view.item.$favorite}}' },
          { type: 'text', text: t('New: {episode}', { episode: '{{view.item.$newLabel}}' }), color: 'accent', bold: true, size: 15, padding: [10, 8, 10, 8], when: '{{view.item.$newCount}}' },
          seasons.length > 1 && {
            type: 'list', id: 'seasons', direction: 'horizontal', items: seasons.map(({ id, title, items }) => ({ id, title, items })),
            focus: 'pill', gap: 6, selected: '{{state.season}}', initial: start?.id,
            onFocus: { set: { season: '{{item.id}}', episodes: '{{item.items}}' } },
            item: { type: 'text', text: '{{item.title}}' },
          },
        ].filter(Boolean),
      },
      { type: 'spacer', height: 10 },
      {
        type: 'list', id: 'episodes', weight: 1, items: '{{state.episodes}}', focus: 'row', itemHeight: 88,
        background: 'panel', radius: 12, padding: 8, autofocus: true,
        // The episode to carry on with (apps that know "initial" for autofocus start there).
        initial: info.start?.episode,
        empty: t('No episodes found'),
        // A started episode carries on where you were. "Start over" next to its row (apps without row buttons:
        // hold OK).
        onClick: { play: '{{item}}', position: '{{item.resume}}' },
        onLongClick: { play: '{{item}}', position: 0 },
        buttons: [{ text: t('↺ Start over'), onClick: { play: '{{item}}', position: 0 }, when: '{{item.resume}}' }],
        item: {
          type: 'row', align: 'center', children: [
            { type: 'text', text: '{{item.subtitle}}', style: 'soft', size: 15, width: 96, maxLines: 1 },
            { type: 'image', src: '{{item.image}}', fallback: '{{item.title}}', fit: 'cover', width: 96, height: 54 },
            { type: 'spacer', width: 16 },
            {
              type: 'column', weight: 1, children: [
                { type: 'text', text: '{{item.title}}', style: 'body', size: 17, maxLines: 1 },
                { type: 'text', text: '{{item.description}}', style: 'soft', size: 13, maxLines: 1, unless: '{{item.resume}}' },
                // A started episode, like its card in the history: who started it and when, what is left, how far.
                {
                  type: 'row', align: 'center', padding: [0, 4, 0, 0], when: '{{item.resume}}', children: [
                    { type: 'text', text: '{{item.startedBy}}  ·  ', style: 'soft', size: 13, when: '{{item.startedBy}}' },
                    { type: 'time', value: '{{item.lastAt}}', format: 'datetime', style: 'soft', size: 13, when: '{{item.lastAt}}' },
                    { type: 'text', text: '      {{item.left}}', style: 'soft', size: 13, when: '{{item.left}}' },
                  ],
                },
                { type: 'progress', value: '{{item.progress}}', when: '{{item.progress}}', width: 360, padding: [0, 8, 0, 0] },
              ],
            },
            { type: 'text', text: t('Resume'), style: 'body', size: 14, padding: [0, 0, 6, 0], when: '{{item.resume}}' },
            { type: 'text', text: t('{m} min', { m: '{{item.minutes}}' }), style: 'soft', size: 13, when: '{{item.minutes}}', unless: '{{item.resume}}' },
            // Seen.
            { type: 'text', text: '✓', color: 'accent', bold: true, size: 20, padding: [14, 0, 0, 0], when: '{{item.seen}}' },
          ],
        },
      },
    ],
    // The series itself, for the info panel and the favourite button.
    view: { item },
  };
}

/**
 * A film: the info panel, then Play – or, when the room has started it, "Continue from 34:10" and "Start over"
 * with who started it, when and what is left. Play on what already plays opens it in fullscreen (the apps
 * handle that), "Start over" always starts it from the beginning.
 */
function filmView(t, item, p) {
  const started = Boolean(p?.started);
  return {
    type: 'column',
    children: [
      bigHero('view.item'),
      { type: 'spacer', height: 18 },
      {
        type: 'row', gap: 8, align: 'center', children: [
          started
            ? { type: 'button', text: t('▶ Continue from {time}', { time: p.label }), autofocus: true, onClick: { play: '{{view.item}}', position: p.position } }
            : { type: 'button', text: t('▶ Play'), autofocus: true, onClick: { play: '{{view.item}}' } },
          started && { type: 'button', text: t('↺ Start over'), onClick: { play: '{{view.item}}', position: 0 } },
          { type: 'button', text: t('☆ Add to favorites'), onClick: { favorite: '{{view.item}}' }, unless: '{{view.item.$favorite}}' },
          { type: 'button', text: t('★ Favorite'), selected: true, onClick: { favorite: '{{view.item}}' }, when: '{{view.item.$favorite}}' },
          p?.seen && { type: 'text', text: t('✓ Seen'), color: 'accent', bold: true, size: 15, padding: [10, 8, 10, 8] },
        ].filter(Boolean),
      },
      started && {
        type: 'column', padding: [14, 4, 0, 0], children: [
          {
            type: 'row', align: 'center', children: [
              p.by && { type: 'text', text: t('{name} started it', { name: p.by }) + '  ·  ', style: 'soft', size: 14 },
              p.at && { type: 'time', value: p.at, format: 'datetime', style: 'soft', size: 14 },
              p.left && { type: 'text', text: '      ' + p.left, style: 'soft', size: 14 },
            ].filter(Boolean),
          },
          p.progress && { type: 'progress', value: p.progress, width: 420, padding: [0, 8, 0, 0] },
        ].filter(Boolean),
      },
    ].filter(Boolean),
    view: { item },
  };
}

/** A taller info panel for one film: backdrop, poster, title, facts, the whole description, director and cast. */
function bigHero(path) {
  const v = (field) => `{{${path}.${field}}}`;
  return {
    type: 'box', height: 360, width: 'fill', background: 'panel', radius: 12, children: [
      { type: 'image', src: `{{${path}.backdrop || ${path}.image}}`, fit: 'cover', align: 'centerEnd', width: '70%', height: 'fill', opacity: 0.6 },
      { type: 'box', width: 'fill', height: 'fill', background: 'heroFade' },
      {
        type: 'row', padding: 24, height: 'fill', children: [
          { type: 'image', src: v('image'), fallback: v('title'), fit: 'cover', aspect: 0.6667, height: 'fill', radius: 8 },
          { type: 'spacer', width: 28 },
          {
            type: 'column', weight: 1, padding: [0, 6, 0, 0], children: [
              { type: 'text', text: v('title'), style: 'title', maxLines: 2 },
              { type: 'spacer', height: 6 },
              { type: 'text', join: [v('year'), v('genre'), v('length'), `★ ${v('rating')}`], color: 'gold', size: 15 },
              { type: 'spacer', height: 12 },
              { type: 'text', text: v('description'), style: 'dim', size: 15, maxLines: 6 },
              { type: 'spacer', height: 10 },
              { type: 'text', text: v('director'), style: 'soft', size: 14, maxLines: 1, when: v('director') },
              { type: 'text', text: v('cast'), style: 'soft', size: 14, maxLines: 2, when: v('cast') },
            ],
          },
        ],
      },
    ],
  };
}

/** The overlay on top of a live channel: number, name, what is on now and next, and the key hints. */
function liveOverlay(t) {
  return {
    type: 'box', width: 'fill', height: 'fill', children: [
      { type: 'topbar', align: 'topStart' },
      {
        type: 'column', align: 'bottomStart', width: 'fill', background: 'bottomFade', padding: [56, 80, 56, 40],
        data: { name: 'now', params: { id: '{{media.id}}' }, refresh: 60 },
        children: [
          {
            type: 'row', align: 'center', children: [
              { type: 'image', src: '{{media.image}}', fallback: '{{media.title}}', fit: 'contain', width: 150, height: 84, radius: 10 },
              { type: 'spacer', width: 24 },
              {
                type: 'column', weight: 1, children: [
                  {
                    type: 'row', align: 'center', children: [
                      { type: 'text', text: '{{item.number}}  ', style: 'dim', size: 20, when: '{{item.number}}' },
                      { type: 'text', text: '{{media.title}}', style: 'title', size: 26, maxLines: 1 },
                      { type: 'spacer', width: 12 },
                      { type: 'badge', text: 'LIVE', color: 'live' },
                    ],
                  },
                  { type: 'spacer', height: 6 },
                  { type: 'text', text: '{{item.now.title}}', fallback: t('No programme information'), size: 19, maxLines: 1 },
                  {
                    type: 'row', align: 'center', padding: [0, 10, 0, 0], when: '{{item.now}}', children: [
                      { type: 'time', value: '{{item.now.start}}', style: 'dim', size: 14 },
                      { type: 'progress', start: '{{item.now.start}}', end: '{{item.now.end}}', weight: 1, padding: [12, 0, 12, 0] },
                      { type: 'time', value: '{{item.now.end}}', style: 'dim', size: 14 },
                    ],
                  },
                  {
                    type: 'row', padding: [0, 8, 0, 0], when: '{{item.next}}', children: [
                      { type: 'text', text: t('Up next'), style: 'dim', size: 15 },
                      { type: 'text', text: '  ', size: 15 },
                      { type: 'time', value: '{{item.next.start}}', style: 'dim', size: 15 },
                      { type: 'text', text: '  {{item.next.title}}', style: 'dim', size: 15, maxLines: 1 },
                    ],
                  },
                ],
              },
            ],
          },
          { type: 'spacer', height: 16 },
          {
            type: 'row', children: [
              { type: 'text', text: '{{player.status}}', color: 'status', size: 14 },
              { type: 'spacer', weight: 1 },
              { type: 'text', text: '{{player.hints}}', style: 'faint', size: 13 },
            ],
          },
        ],
      },
    ],
  };
}

/** A short answer with an OK button – after booking or removing a recording. `backs`: how many views OK closes. */
function noticeView(t, { title, lines = [], backs = 1 }) {
  return {
    type: 'column', padding: [60, 80, 60, 80], children: [
      { type: 'text', text: title, style: 'title', maxLines: 2 },
      { type: 'spacer', height: 14 },
      ...lines.filter(Boolean).map((text) => ({ type: 'text', text, style: 'dim', size: 16, maxLines: 3 })),
      { type: 'spacer', height: 28 },
      { type: 'button', text: t('OK'), autofocus: true, onClick: Array.from({ length: backs }, () => ({ back: true })) },
    ],
  };
}

/** Recordings: ready ones play (from where you were), the others show what is going on. Hold OK – remove. */
function recordingsView(t, items) {
  return {
    type: 'column',
    children: [
      { type: 'text', text: t('Recordings'), style: 'title', padding: [0, 0, 10, 4] },
      {
        type: 'list', id: 'recordings', weight: 1, items, focus: 'row', itemHeight: 76,
        background: 'panel', radius: 12, padding: 8, autofocus: true,
        empty: t('Nothing recorded yet. Hold OK on a programme in the guide to record it.'),
        onClick: { if: '{{item.ready}}', then: { play: '{{item}}', position: '{{item.resume}}' }, else: { open: 'recording', params: { id: '{{item.recId}}' } } },
        onLongClick: { open: 'recording', params: { id: '{{item.recId}}' } },
        item: {
          type: 'row', align: 'center', children: [
            {
              type: 'column', weight: 1, children: [
                {
                  type: 'row', align: 'center', children: [
                    { type: 'badge', text: '● REC', color: 'live', when: '{{item.live}}', padding: [0, 0, 8, 0] },
                    { type: 'text', text: '{{item.title}}', style: 'body', size: 17, maxLines: 1 },
                  ],
                },
                { type: 'text', text: '{{item.rowSub}}', style: 'soft', size: 13, maxLines: 1 },
                { type: 'progress', value: '{{item.progress}}', when: '{{item.progress}}', width: 360, padding: [0, 6, 0, 0] },
              ],
            },
            { type: 'text', text: '{{item.state}}', style: 'dim', size: 14, padding: [0, 0, 8, 0], when: '{{item.state}}' },
            { type: 'text', text: '✓', color: 'accent', bold: true, size: 20, padding: [14, 0, 0, 0], when: '{{item.seen}}' },
          ],
        },
      },
      { type: 'spacer', height: 8 },
      { type: 'text', text: t('OK  –  play   ·   Hold OK  –  remove'), style: 'faint', size: 13 },
    ],
  };
}

/** One recording: what it is, and Play / Remove (Cancel for one not started). */
function recordingView(t, item) {
  return {
    type: 'column', padding: [60, 80, 60, 80], view: { item },
    children: [
      { type: 'text', text: '{{view.item.title}}', style: 'title', maxLines: 2 },
      { type: 'spacer', height: 8 },
      { type: 'text', text: '{{view.item.rowSub}}', style: 'dim', size: 16 },
      { type: 'text', text: '{{view.item.stateLong}}', color: 'gold', size: 16, when: '{{view.item.stateLong}}' },
      { type: 'spacer', height: 12 },
      { type: 'text', text: '{{view.item.description}}', style: 'dim', size: 15, maxLines: 5, when: '{{view.item.description}}' },
      { type: 'spacer', height: 28 },
      {
        type: 'row', gap: 12, children: [
          { type: 'button', text: t('▶ Play'), autofocus: true, onClick: { play: '{{view.item}}', position: '{{view.item.resume}}' }, when: '{{view.item.ready}}' },
          { type: 'button', text: '{{view.item.removeLabel}}', onClick: { open: 'recording-remove', params: { id: '{{view.item.recId}}' } } },
          { type: 'button', text: t('Back'), onClick: { back: true } },
        ],
      },
    ],
  };
}


// ---- core.js
// Standalone IPTV for Couchmate: runs inside the app (no server), straight against the provider –
// Xtream codes (live TV, movies, series, the guide) or an M3U playlist (live TV).
//
// It runs in the app's small JavaScript engine (QuickJS): no Node, no imports, everything synchronous. The app
// gives it `host`:
//   host.fetch(url, optionsJson) → the answer's text (throws on an error status). { "cache": true }: the app keeps
//     the answer on the TV and gives it straight away next time (fetching a fresh one in the background)
//   host.fetchMany(urlsJson) → JSON array of texts (null where it failed) – fetched side by side
//   host.settings() → JSON of the source chosen in the app's settings
//   host.watched(idsJson) → JSON { id: { position, duration, finished, at } } from the app's history
//   host.log(text)
// The views (views.mjs, the same as the server's IPTV plugin) are bundled in front of this file by build.py.

const S = JSON.parse(host.settings() || '{}');
const t = (s, vars) => (vars ? { $t: String(s), vars } : { $t: String(s) });

const str = (v) => (v === null || v === undefined ? '' : String(v));
const clean = (v, max) => str(v).replace(/[\u0000-\u001f]/g, '').trim().slice(0, max);
const asArray = (v) => (Array.isArray(v) ? v : v && typeof v === 'object' ? Object.values(v) : []);
const pad2 = (n) => String(n).padStart(2, '0');
const ID = /^[A-Za-z0-9_-]{1,64}$/;
const EXT = /^[A-Za-z0-9]{1,8}$/;
const b64 = (v) => {
  const s = str(v);
  if (!s || s.length % 4 !== 0 || !/^[A-Za-z0-9+/]+={0,2}$/.test(s)) return s;
  try { const d = decodeURIComponent(escape(atobPolyfill(s))); return d.includes('�') ? s : d; } catch (e) { return s; }
};
function atobPolyfill(s) {
  const chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  let out = '';
  let buffer = 0, bits = 0;
  for (const c of s.replace(/=+$/, '')) {
    buffer = (buffer << 6) | chars.indexOf(c);
    bits += 6;
    if (bits >= 8) { bits -= 8; out += String.fromCharCode((buffer >> bits) & 0xff); }
  }
  return out;
}
const fold = (s) => str(s).normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
const cleanTitle = (name) => str(name).replace(/\s*[\[(][^\])]*[\])]/g, '').replace(/\s{2,}/g, ' ').trim() || str(name);
const searchable = (name) => fold(name).replace(/[\[(|][^\])|]*[\])|]/g, ' ').replace(/[^a-z0-9]+/g, ' ').trim();
const qs = (o) => Object.keys(o).map((k) => `${encodeURIComponent(k)}=${encodeURIComponent(o[k])}`).join('&');
const img = (v) => { const u = clean(v, 1000); return /^https?:\/\//i.test(u) ? u : null; };
const rating = (v) => (Number(v) > 0 ? Number(v) : null);
const clock = (sec) => {
  const s = Math.max(0, Math.round(sec));
  return s >= 3600 ? `${Math.floor(s / 3600)}:${pad2(Math.floor(s / 60) % 60)}:${pad2(s % 60)}` : `${Math.floor(s / 60)}:${pad2(s % 60)}`;
};

const M3U = S.source === 'm3u';
const XT = { url: str(S.xtreamUrl).trim().replace(/\/+$/, ''), user: str(S.user).trim(), pass: str(S.pass).trim() };
if (XT.url && !/^https?:\/\//i.test(XT.url)) XT.url = `http://${XT.url}`;
const configured = M3U ? Boolean(str(S.m3uUrl).trim()) : Boolean(XT.url && XT.user && XT.pass);

// ------------------------------------------------------------------ Xtream

const KINDS = {
  live: { cats: 'get_live_categories', items: 'get_live_streams' },
  movies: { cats: 'get_vod_categories', items: 'get_vod_streams' },
  series: { cats: 'get_series_categories', items: 'get_series' },
};
const cache = {};
// What the app may keep on the TV (the catalogue changes slowly) – not the guide.
const KEEP = /^(get_(live|vod)_(categories|streams)|get_series(_categories|_info)?|get_vod_info)$/;
function xtream(params, ttlMs = 5 * 60 * 1000) {
  const q = qs(Object.assign({ username: XT.user, password: XT.pass }, params));
  const hit = cache[q];
  if (hit && Date.now() - hit.t < ttlMs) return hit.data;
  const data = JSON.parse(host.fetch(`${XT.url}/player_api.php?${q}`, KEEP.test(params.action) ? '{"cache":true}' : '{}'));
  cache[q] = { t: Date.now(), data };
  return data;
}
/** Several Xtream calls side by side (e.g. the guide for a screenful of channels); fills the cache. */
function xtreamMany(paramList, ttlMs = 10 * 60 * 1000) {
  const keys = paramList.map((p) => qs(Object.assign({ username: XT.user, password: XT.pass }, p)));
  const missing = keys.filter((k) => !(cache[k] && Date.now() - cache[k].t < ttlMs));
  if (missing.length) {
    const urls = missing.map((k) => `${XT.url}/player_api.php?${k}`);
    let bodies;
    if (typeof host.fetchMany === 'function') bodies = JSON.parse(host.fetchMany(JSON.stringify(urls)));
    else bodies = urls.map((u) => { try { return host.fetch(u, '{}'); } catch (e) { return null; } });
    missing.forEach((k, i) => { try { if (bodies[i] !== null) cache[k] = { t: Date.now(), data: JSON.parse(bodies[i]) }; } catch (e) { /* skipped */ } });
  }
  return keys.map((k) => (cache[k] ? cache[k].data : null));
}
const streamUrl = (kind, id, ext) => `${XT.url}/${kind}/${encodeURIComponent(XT.user)}/${encodeURIComponent(XT.pass)}/${id}.${ext}`;

const toItem = {
  live: (x) => ({ id: `live:${str(x.stream_id)}`, kind: 'channel', live: true, title: clean(x.name, 200), image: img(x.stream_icon), number: Number(x.num) || null }),
  movies: (x) => ({
    id: `movie:${str(x.stream_id)}:${EXT.test(str(x.container_extension)) ? x.container_extension : 'mp4'}`, kind: 'movie', action: 'open', view: 'film',
    title: cleanTitle(clean(x.name, 200)), image: img(x.stream_icon), description: clean(x.plot, 1000) || null,
    year: clean(x.year, 8) || (/[\[(]((?:19|20)\d{2})[\])]/.exec(str(x.name)) || [])[1] || null, genre: clean(x.genre, 100) || null, rating: rating(x.rating),
  }),
  series: (x) => ({
    id: `series:${str(x.series_id)}`, kind: 'series', action: 'open', view: 'show',
    title: cleanTitle(clean(x.name, 200)), image: img(x.cover), backdrop: img(asArray(x.backdrop_path)[0]),
    description: clean(x.plot, 1000) || null, year: clean(x.releaseDate || x.release_date, 10).slice(0, 4) || null,
    genre: clean(x.genre, 100) || null, rating: rating(x.rating),
  }),
};

// ------------------------------------------------------------------ M3U

let m3u = null; // { channels: [{ id, title, image, group, url, tvgId }], groups: [{ id, title }] }
function playlist() {
  if (m3u && Date.now() - m3u.t < 6 * 3600 * 1000) return m3u;
  const text = host.fetch(str(S.m3uUrl).trim(), '{"cache":true}');
  const channels = [];
  const groups = [];
  const seen = {};
  let info = null;
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line) continue;
    if (line.startsWith('#EXTINF')) {
      const attr = (n) => (new RegExp(`${n}="([^"]*)"`).exec(line) || [])[1] || '';
      info = { title: clean(line.slice(line.lastIndexOf(',') + 1), 200), image: img(attr('tvg-logo')), group: clean(attr('group-title'), 200) || 'Channels', tvgId: attr('tvg-id') };
      continue;
    }
    if (line.startsWith('#')) continue;
    if (!info) continue;
    const n = channels.length;
    const gid = `g${Object.keys(seen).length}`;
    if (!(info.group in seen)) { seen[info.group] = gid; groups.push({ id: gid, title: info.group }); }
    channels.push({ id: `live:${n}`, kind: 'channel', live: true, title: info.title || `Channel ${n + 1}`, image: info.image, number: n + 1, group: seen[info.group], url: line, tvgId: info.tvgId });
    info = null;
  }
  m3u = { t: Date.now(), channels, groups };
  return m3u;
}

// ------------------------------------------------------------------ catalogue

function categories(kind) {
  if (M3U) return kind === 'live' ? playlist().groups : [];
  return asArray(xtream({ action: KINDS[kind].cats }, 30 * 60 * 1000))
    .map((c) => ({ id: str(c.category_id), title: clean(c.category_name, 200) || 'Unknown' }))
    .filter((c) => ID.test(c.id));
}

function groupItems(kind, group) {
  if (M3U) return kind === 'live' ? playlist().channels.filter((c) => !group || group === 'all' || c.group === group).map(publicChannel) : [];
  // The provider's own grouping (an item's category_id in the whole list is not always the group it is shown in).
  // Each group is kept on the TV and in memory, so only the first visit waits.
  const params = { action: KINDS[kind].items };
  if (group && group !== 'all') params.category_id = group;
  return asArray(xtream(params, 30 * 60 * 1000)).map(toItem[kind]);
}
const publicChannel = (c) => ({ id: c.id, kind: c.kind, live: true, title: c.title, image: c.image, number: c.number });

const lists = {};
function catalog(kind) {
  const hit = lists[kind];
  if (hit && Date.now() - hit.t < 30 * 60 * 1000) return hit.list;
  let list;
  if (M3U) list = kind === 'live' ? playlist().channels.map((c) => ({ item: publicChannel(c), category: c.group, key: searchable(c.title) })) : [];
  else list = asArray(xtream({ action: KINDS[kind].items }, 30 * 60 * 1000)).map((x) => { const item = toItem[kind](x); return { item, category: str(x.category_id) || null, key: searchable(item.title) }; });
  lists[kind] = { t: Date.now(), list };
  return list;
}

function rank(key, words, phrase) {
  if (!words.every((w) => key.includes(w))) return -1;
  if (key === phrase) return 0;
  if (key.startsWith(phrase)) return 1;
  if (words.every((w) => key.startsWith(w) || key.includes(' ' + w))) return 2;
  return 3;
}
function searchAll(q, limit = 40) {
  const phrase = searchable(q);
  const words = phrase.split(' ').filter(Boolean);
  const out = { live: [], movies: [], series: [] };
  if (!words.length) return out;
  for (const kind of Object.keys(KINDS)) {
    let list = [];
    try { list = catalog(kind); } catch (e) { list = []; }
    const seen = {};
    out[kind] = list.map((e) => ({ e, r: rank(e.key, words, phrase) }))
      .filter((x) => x.r >= 0 && !seen[x.e.item.id] && (seen[x.e.item.id] = true))
      .sort((a, b) => a.r - b.r || a.e.key.length - b.e.key.length)
      .slice(0, limit).map((x) => x.e.item);
  }
  return out;
}

// ------------------------------------------------------------------ the guide

const liveId = (id) => (/^live:([A-Za-z0-9_-]{1,64})$/.exec(str(id)) || [])[1] || null;
function shortEpg(sid, limit = 6) {
  if (M3U) return [];
  const d = xtream({ action: 'get_short_epg', stream_id: sid, limit }, 10 * 60 * 1000);
  return asArray(d.epg_listings).map((e) => ({
    title: clean(b64(e.title), 200), description: clean(b64(e.description), 1000) || null,
    start: Number(e.start_timestamp) || 0, end: Number(e.stop_timestamp) || 0,
  }));
}
const channelNames = () => { const m = {}; for (const e of catalog('live')) m[e.item.id] = e.item.title; return m; };
/** A guide that only names the channel ("dummy" programmes) says nothing – left out. */
function realOnly(list, name) {
  const plain = (v) => str(v).normalize('NFC').trim().toLowerCase();
  const n = plain(name);
  return n && list.length && list.every((e) => plain(e.title) === n) ? [] : list;
}
/** 24/7 channels: their show all day. */
function guessed(name) {
  if (!/^24\/7\s/i.test(name)) return null;
  const show = str(name).replace(/^24\/7\s*/i, '').replace(/\[[^\]]*\]/g, ' ').replace(/(\s+(FHD|UHD|HD|SD|4K|[A-Z]{2}))+\s*$/, '').trim();
  const now = Math.floor(Date.now() / 1000);
  const start = now - (now % 3600);
  return show ? [{ title: show, description: null, start, end: start + 24 * 3600 }] : null;
}
function epgFor(ids) {
  const now = Date.now() / 1000;
  const names = channelNames();
  const out = {};
  // Fetched side by side first; shortEpg() then finds them in the cache.
  if (!M3U) xtreamMany(ids.slice(0, 60).map(liveId).filter(Boolean).map((sid) => ({ action: 'get_short_epg', stream_id: sid, limit: 6 })));
  for (const id of ids.slice(0, 60)) {
    const sid = liveId(id);
    if (!sid) continue;
    let l = [];
    try { l = realOnly(shortEpg(sid), names[id]).filter((e) => e.end > now).sort((a, b) => a.start - b.start).slice(0, 4); } catch (e) { l = []; }
    if (!l.length) l = guessed(names[id] || '') || [];
    if (l.length) out[id] = l;
  }
  return out;
}
function guideFor(id) {
  const sid = liveId(id);
  if (!sid) return [];
  const now = Date.now() / 1000;
  const name = channelNames()[id];
  const real = realOnly(shortEpg(sid, 200), name).filter((e) => e.end > now).slice(0, 120);
  return real.length ? real : guessed(name || '') || [];
}

// ------------------------------------------------------------------ series and films

function seriesInfo(seriesId) {
  const d = xtream({ action: 'get_series_info', series_id: seriesId });
  const info = d.info || {};
  const eps = d.episodes;
  const groups = Array.isArray(eps) ? eps.map((v) => [null, v]) : Object.entries(eps || {});
  const seasons = {};
  for (const [key, value] of groups) {
    const list = Array.isArray(value) ? value : value && typeof value === 'object' && 'id' in value ? [value] : [];
    for (const e of list) {
      const season = Number(e.season ?? key ?? 0) || 0;
      const num = Number(e.episode_num) || 0;
      const ext = EXT.test(str(e.container_extension)) ? e.container_extension : 'mp4';
      if (!ID.test(str(e.id))) continue;
      (seasons[season] = seasons[season] || []).push({
        id: `episode:${str(e.id)}:${ext}:${seriesId}`, season, episode: num, label: `S${pad2(season)}E${pad2(num)}`,
        name: clean(e.title, 200) || null, image: img(e.info && e.info.movie_image), description: clean(e.info && e.info.plot, 1000) || null,
        duration: Number(e.info && e.info.duration_secs) || null,
      });
    }
  }
  return {
    id: seriesId, title: clean(info.name, 200), image: img(info.cover), backdrop: img(asArray(info.backdrop_path)[0]),
    description: clean(info.plot, 1500) || null, year: clean(info.releaseDate || info.release_date, 10).slice(0, 4) || null,
    genre: clean(info.genre, 100) || null, rating: rating(info.rating),
    seasons: Object.keys(seasons).map(Number).sort((a, b) => a - b).map((s) => ({ season: s, episodes: seasons[s].sort((a, b) => a.episode - b.episode) })),
  };
}
const episodeItem = (info, e) => ({ id: e.id, kind: 'episode', title: e.name || t('Episode {n}', { n: e.episode }), subtitle: e.label, image: e.image || info.image, description: e.description, duration: e.duration });

function watched(ids) { try { return JSON.parse(host.watched(JSON.stringify(ids)) || '{}'); } catch (e) { return {}; } }
function watchProgress(info) {
  const all = [];
  for (const x of info.seasons) for (const e of x.episodes) all.push({ e, season: x.season });
  const w = watched(all.map((a) => a.e.id));
  const of = (e) => {
    const x = w[e.id];
    if (!x) return { seen: false, started: false, position: 0, duration: e.duration || 0, at: 0 };
    const duration = x.duration || e.duration || 0;
    const seen = x.finished || (duration > 0 && duration - x.position <= Math.min(300, duration * 0.08));
    return { seen, started: !seen && x.position >= 30, position: Math.round(x.position), duration, at: x.at || 0, by: x.by || null };
  };
  return {
    of,
    target() {
      const paused = all.map((a) => Object.assign({}, a, { p: of(a.e) })).filter((a) => a.p.started).sort((a, b) => b.p.at - a.p.at)[0];
      if (paused) return { e: paused.e, season: paused.season };
      const main = all.filter((a) => a.season);
      let last = -1;
      main.forEach((a, i) => { if (of(a.e).seen) last = i; });
      const next = last >= 0 ? main[last + 1] : null;
      return next ? { e: next.e, season: next.season } : null;
    },
  };
}
const remaining = (p) => {
  const left = Math.max(1, Math.round((p.duration - p.position) / 60));
  return left >= 60 ? t('{h} h {m} min remaining', { h: Math.floor(left / 60), m: left % 60 }) : t('{m} min remaining', { m: left });
};

// ------------------------------------------------------------------ the plugin

const LIVE_PLAYER = {
  keys: { ok: 'channels', up: 'channels', down: 'settings', left: 'channel_up', right: 'channel_down' },
  channels: true, guide: true,
  settings: [{ type: 'audio', title: t('Audio') }, { type: 'subtitles', title: t('Subtitles') }],
  overlay: liveOverlay(t),
};
const VOD_PLAYER = {
  keys: { ok: 'pause', up: 'info', down: 'settings', left: 'seek_back', right: 'seek_forward' },
  settings: [{ type: 'audio', title: t('Audio') }, { type: 'subtitles', title: t('Subtitles') }],
};
const EPISODE_PLAYER = Object.assign({}, VOD_PLAYER, { upNextBefore: 10 });

const message = (text) => ({ type: 'column', padding: 20, children: [{ type: 'text', text, style: 'dim' }] });

var plugin = {
  name: 'IPTV',
  version: typeof PLUGIN_VERSION === 'string' ? PLUGIN_VERSION : '',
  player: VOD_PLAYER,

  /**
   * The big lists to fetch in advance (the whole catalogue): the app fetches them beside the plugin while it waits,
   * so the first search finds them at once and nothing else waits for them.
   */
  /**
   * For the app's own search (fast, beside the plugin): which kept lists to search and how an entry becomes an
   * item. "{field}" is filled from the entry; defaults stand in for missing or odd values. M3U is searched here.
   */
  searchSources() {
    if (!configured || M3U) return [];
    const url = (action) => `${XT.url}/player_api.php?${qs(Object.assign({ username: XT.user, password: XT.pass }, { action }))}`;
    return [
      { id: 'live', title: t('Live TV'), style: 'channels', url: url(KINDS.live.items), fields: ['stream_id', 'name', 'stream_icon', 'num'],
        item: { id: 'live:{stream_id}', kind: 'channel', live: true, title: '{name}', image: '{stream_icon}', number: '{num}' } },
      { id: 'movies', title: t('Movies'), style: 'poster', url: url(KINDS.movies.items), cleanTitle: true,
        fields: ['stream_id', 'name', 'stream_icon', 'container_extension'], defaults: { container_extension: 'mp4' },
        item: { id: 'movie:{stream_id}:{container_extension}', kind: 'movie', action: 'open', view: 'film', title: '{name}', image: '{stream_icon}' } },
      { id: 'series', title: t('Series'), style: 'poster', url: url(KINDS.series.items), cleanTitle: true, fields: ['series_id', 'name', 'cover'],
        item: { id: 'series:{series_id}', kind: 'series', action: 'open', view: 'show', title: '{name}', image: '{cover}' } },
    ];
  },

  warmUrls() {
    if (!configured) return [];
    if (M3U) return [str(S.m3uUrl).trim()];
    // The groups and the whole lists of live TV, films and series – everything the menus open with.
    const url = (action) => `${XT.url}/player_api.php?${qs(Object.assign({ username: XT.user, password: XT.pass }, { action }))}`;
    return Object.keys(KINDS).flatMap((k) => [url(KINDS[k].cats), url(KINDS[k].items)]);
  },

  menu() {
    if (!configured) return [];
    const out = [{ id: 'live', title: t('Live TV'), icon: 'M21 6h-7.59l3.29-3.29L16 2l-4 4-4-4-.71.71L10.59 6H3c-1.1 0-2 .89-2 2v12c0 1.1.9 2 2 2h18c1.1 0 2-.9 2-2V8c0-1.11-.9-2-2-2zm0 14H3V8h18v12zM9 10v8l7-4z' }];
    if (!M3U) {
      out.push({ id: 'movies', title: t('Movies'), icon: 'M18 4l2 4h-3l-2-4h-2l2 4h-3l-2-4H8l2 4H7L5 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V4h-4z' });
      out.push({ id: 'series', title: t('Series'), icon: 'M4 6H2v14c0 1.1.9 2 2 2h14v-2H4V6zm16-4H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-8 12.5v-9l6 4.5-6 4.5z' });
    }
    return out;
  },

  view(id, params) {
    if (!configured) return message(t('Add your IPTV provider in the settings.'));
    if (id === 'live') return liveView(t, categories('live'));
    if (id === 'movies' || id === 'series') return postersView(t, id, categories(id));
    if (id === 'show') {
      const m = /^series:([A-Za-z0-9_-]{1,64})$/.exec(str(params.id));
      if (!m) return message(t('Nothing here.'));
      const info = seriesInfo(m[1]);
      const item = { id: params.id, kind: 'series', action: 'open', view: 'show', title: info.title, image: info.image, backdrop: info.backdrop, description: info.description, year: info.year, genre: info.genre, rating: info.rating };
      const progress = watchProgress(info);
      const episode = (e) => {
        const it = Object.assign(episodeItem(info, e), { minutes: e.duration ? Math.max(1, Math.round(e.duration / 60)) : null });
        const p = progress.of(e);
        if (p.seen) it.seen = true;
        else if (p.started) {
          it.resume = p.position;
          it.resumeLabel = clock(p.position);
          if (p.duration) { it.progress = Math.min(1, p.position / p.duration).toFixed(3); it.left = remaining(p); }
          if (p.at) it.lastAt = Math.round(p.at / 1000);
        }
        return it;
      };
      const target = progress.target();
      return seriesView(t, {
        seasons: info.seasons.map((x) => ({ id: String(x.season), title: x.season ? t('Season {n}', { n: x.season }) : t('Extras'), items: x.episodes.map(episode) })),
        start: target ? { season: String(target.season), episode: target.e.id } : null,
      }, item);
    }
    if (id === 'film') {
      const m = /^movie:([A-Za-z0-9_-]{1,64}):([A-Za-z0-9]{1,8})$/.exec(str(params.id));
      if (!m) return message(t('Nothing here.'));
      const hit = (catalog('movies').find((e) => e.item.id === params.id) || {}).item;
      let d = null;
      try { d = xtream({ action: 'get_vod_info', vod_id: m[1] }); } catch (e) { d = null; }
      const i = (d && d.info) || {};
      const seconds = Number(i.duration_secs) || 0;
      const director = clean(i.director, 200);
      const cast = clean(i.cast || i.actors, 400);
      const item = {
        id: params.id, kind: 'movie', action: 'open', view: 'film',
        title: (hit && hit.title) || cleanTitle(clean((d && d.movie_data && d.movie_data.name) || i.name, 200)) || t('Film'),
        image: (hit && hit.image) || img(i.movie_image || i.cover_big), backdrop: img(asArray(i.backdrop_path)[0]) || null,
        description: clean(i.plot || i.description, 1500) || (hit && hit.description) || null,
        year: (hit && hit.year) || clean(i.releasedate || i.release_date, 10).slice(0, 4) || null,
        genre: (hit && hit.genre) || clean(i.genre, 100) || null, rating: (hit && hit.rating) || rating(i.rating),
        length: seconds ? (seconds >= 3600 ? t('{h} h {m} min', { h: Math.floor(seconds / 3600), m: Math.round(seconds / 60) % 60 }) : t('{m} min', { m: Math.round(seconds / 60) })) : null,
        director: director ? t('Director: {name}', { name: director }) : null,
        cast: cast ? t('Cast: {names}', { names: cast }) : null,
      };
      const film = { id: params.id, duration: seconds };
      const pr = watchProgress({ seasons: [{ season: 1, episodes: [film] }] }).of(film);
      let p = null;
      if (pr.seen) p = { seen: true };
      else if (pr.started) {
        p = { started: true, position: pr.position, label: clock(pr.position), at: pr.at ? Math.round(pr.at / 1000) : null };
        if (pr.duration) { p.progress = Math.min(1, pr.position / pr.duration).toFixed(3); p.left = remaining(pr); }
      }
      return filmView(t, item, p);
    }
    return message(t('Nothing here.'));
  },

  data(name, params) {
    if (name === 'group') return KINDS[params.menu] ? groupItems(params.menu, str(params.group)) : [];
    if (name === 'epg') return epgFor(str(params.ids).split(','));
    if (name === 'guide') return guideFor(str(params.id));
    if (name === 'now') {
      const id = str(params.id);
      const now = Date.now() / 1000;
      const list = epgFor([id])[id] || [];
      const hit = (catalog('live').find((e) => e.item.id === id) || {}).item;
      return { number: (hit && hit.number) || null, now: list.find((p) => p.start <= now && p.end > now) || null, next: list.find((p) => p.start > now) || null };
    }
    if (name === 'channels') {
      const list = catalog('live');
      const cat = (list.find((e) => e.item.id === str(params.id)) || {}).category;
      return cat ? list.filter((e) => e.category === cat).map((e) => e.item) : [];
    }
    return null;
  },

  search(q) {
    const r = searchAll(q);
    return { sections: [
      { id: 'live', title: t('Live TV'), style: 'channels', items: r.live },
      { id: 'movies', title: t('Movies'), style: 'poster', items: r.movies },
      { id: 'series', title: t('Series'), style: 'poster', items: r.series },
    ] };
  },

  resolve(id) {
    let m;
    if ((m = /^live:([A-Za-z0-9_-]{1,64})$/.exec(id))) {
      if (M3U) {
        const c = playlist().channels[Number(m[1])];
        if (!c) throw new Error('That channel is gone');
        return { url: c.url, type: /\.m3u8(\?|$)/i.test(c.url) ? 'hls' : 'file', live: true, kind: 'channel', title: c.title, image: c.image, player: LIVE_PLAYER };
      }
      const hit = (catalog('live').find((e) => e.item.id === id) || {}).item;
      return { url: streamUrl('live', m[1], 'ts'), type: 'file', live: true, kind: 'channel', title: hit && hit.title, image: hit && hit.image, player: LIVE_PLAYER };
    }
    if ((m = /^movie:([A-Za-z0-9_-]{1,64}):([A-Za-z0-9]{1,8})$/.exec(id))) {
      const hit = (catalog('movies').find((e) => e.item.id === id) || {}).item;
      return { url: streamUrl('movie', m[1], m[2]), type: 'file', live: false, kind: 'movie', title: hit && hit.title, image: hit && hit.image, player: VOD_PLAYER };
    }
    if ((m = /^episode:([A-Za-z0-9_-]{1,64}):([A-Za-z0-9]{1,8}):([A-Za-z0-9_-]{1,64})$/.exec(id))) {
      let info = null;
      try { info = seriesInfo(m[3]); } catch (e) { info = null; }
      let e = null;
      if (info) for (const x of info.seasons) for (const ep of x.episodes) if (ep.id === id) e = ep;
      return { url: streamUrl('series', m[1], m[2]), type: 'file', live: false, kind: 'episode', title: info && info.title, subtitle: e ? [e.label, e.name].filter(Boolean).join(' · ') : undefined, image: (e && e.image) || (info && info.image), player: EPISODE_PLAYER };
    }
    throw new Error('Unknown item');
  },

  next(id) {
    const m = /^episode:([^:]+):[^:]+:([A-Za-z0-9_-]{1,64})$/.exec(id);
    if (!m) return null;
    const info = seriesInfo(m[2]);
    const all = [];
    for (const x of info.seasons) for (const e of x.episodes) all.push(e);
    const i = all.findIndex((e) => e.id === id);
    if (i < 0 || i + 1 >= all.length) return null;
    const e = all[i + 1];
    return Object.assign(episodeItem(info, e), { title: info.title, subtitle: [e.label, e.name].filter(Boolean).join(' · ') });
  },
};
