import React, { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import '@fontsource/dm-sans/latin-400.css';
import '@fontsource/dm-sans/latin-600.css';
import '@fontsource/cormorant-garamond/latin-600.css';
import './room.css';
import Lobby from './Lobby.jsx';
import Table from './Table.jsx';
import { DEFAULT_LOCALE, localeCatalog } from './locales.mjs';

async function request(op, fields) {
  const reply = await window.poker.requestReply(op, fields);
  if (!reply.ok) throw Object.assign(new Error(reply.error), { code: reply.code });
  return reply.data;
}
document.documentElement.lang = localeCatalog.get(DEFAULT_LOCALE).tag;

function Room() {
  const [game, setGame] = useState(undefined);
  const [checkingTable, setCheckingTable] = useState(true);
  const [lang, setLang] = useState(DEFAULT_LOCALE);
  const { room } = localeCatalog.get(lang);
  useEffect(() => {
    let current = true;
    request('openTable').then(({ game: open }) => {
      if (current) setGame(open);
    }).catch(() => {
      // The lobby's normal connection check shows an engine failure.
    }).finally(() => { if (current) setCheckingTable(false); });
    return () => { current = false; };
  }, []);
  function changeLanguage(value) {
    if (value === lang) return;
    window.dispatchEvent(new Event('table-conceal'));
    document.documentElement.lang = localeCatalog.get(value).tag;
    setLang(value);
  }
  return <div className="room">
    <header className="room-header">
      <div className="room-brand"><span aria-hidden="true">♠</span> River Room</div>
      <div className="room-utilities"><span className="room-local">
        <i />{room.local}</span>
        <div className="room-languages" role="group" aria-label={room.language}>
          {localeCatalog.available.map(({ id, tag, label }) =>
            <button key={id} lang={tag} aria-pressed={id === lang}
              onClick={() => changeLanguage(id)}>{label}</button>)}
        </div>
      </div>
    </header>
    {game ? <Table initialGame={game} request={request} lang={lang}
        onEnd={() => setGame(undefined)} />
      : !checkingTable && <Lobby lang={lang} request={request} onStart={setGame} />}
  </div>;
}

createRoot(document.getElementById('root')).render(<Room />);
