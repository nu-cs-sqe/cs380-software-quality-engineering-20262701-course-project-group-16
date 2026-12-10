const { contextBridge, ipcRenderer } = require('electron');

function requestReply(op, fields = {}) {
  return ipcRenderer.invoke('poker:command', { ...fields, op });
}

contextBridge.exposeInMainWorld('poker', {
  requestReply,
  request: async (op, fields) => {
    const reply = await requestReply(op, fields);
    if (!reply.ok) throw Object.assign(new Error(reply.error), { code: reply.code });
    return reply.data;
  },
});
ipcRenderer.on('poker:conceal', () => window.dispatchEvent(new Event('table-conceal')));
