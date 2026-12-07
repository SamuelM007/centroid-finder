// Used by `npm start`: waits until the backend answers, so the website doesn't open before it's ready.
// There's no time limit: if the server fails to start, `concurrently --kill-others` stops this too.
const url = `${process.env.BACKEND_URL ?? 'http://localhost:8080'}/api/health`;

const isUp = async () => {
  try {
    return (await fetch(url, { signal: AbortSignal.timeout(2000) })).ok;
  } catch {
    return false; // not accepting connections yet
  }
};

console.log('Waiting for the server to start...');
while (!(await isUp())) {
  await new Promise((resolve) => setTimeout(resolve, 500));
}
console.log('Server is ready.');
