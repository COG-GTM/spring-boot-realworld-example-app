// Baseline load mix used to calibrate the targets in docs/SLO.md.
// Start the app (./gradlew bootRun, fresh dev.db), then: k6 run --out json=out.json docs/slo/baseline-load.js
// Requests are tagged with group=<SLO endpoint group>; compute per-group percentiles from out.json.
// Run it only against a local, disposable instance and delete dev.db afterwards. Seed accounts get a random password per run
// (or SEED_PASSWORD, to reuse accounts from an earlier run; each rerun adds another 200 articles and 400 comments, so use a
// fresh dev.db for numbers comparable to docs/SLO.md). Latency percentiles for the SLI: filter http_req_duration on expected_response:true.
import http from 'k6/http';
import { check } from 'k6';
const B = 'http://localhost:8080';
const J = { headers: { 'Content-Type': 'application/json' } };
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 499 }));
export const options = {
  scenarios: {
    mix: { executor: 'constant-vus', vus: 10, duration: '60s' },
  },
};
export function setup() {
  const pw = __ENV.SEED_PASSWORD || `pw-${Math.random().toString(36).slice(2)}${Math.random().toString(36).slice(2)}`;
  const users = [];
  for (let i = 0; i < 20; i++) {
    const u = { username: `u${i}`, email: `u${i}@x.io`, password: pw };
    let r = http.post(`${B}/users`, JSON.stringify({ user: u }), J);
    if (r.status !== 201) r = http.post(`${B}/users/login`, JSON.stringify({ user: { email: u.email, password: u.password } }), J);
    const token = r.status === 200 || r.status === 201 ? r.json('user.token') : null;
    if (!token) throw new Error(`seed: signup/login failed for ${u.username} (HTTP ${r.status})`);
    users.push({ name: u.username, email: u.email, token });
  }
  const slugs = [];
  for (let i = 0; i < 200; i++) {
    const u = users[i % users.length];
    const r = http.post(`${B}/articles`, JSON.stringify({ article: { title: `seed ${i} ${Date.now()}`, description: 'd', body: 'b'.repeat(500), tagList: [`t${i % 10}`, 'all'] } }),
      { headers: { 'Content-Type': 'application/json', Authorization: `Token ${u.token}` } });
    if (r.status === 200) slugs.push(r.json('article.slug'));
  }
  if (slugs.length < 200) throw new Error(`seed: only ${slugs.length}/200 articles created`);
  let follows = 0, comments = 0;
  for (let i = 0; i < users.length; i++) for (let j = 1; j <= 5; j++) {
    const r = http.post(`${B}/profiles/${users[(i + j) % users.length].name}/follow`, null, { headers: { Authorization: `Token ${users[i].token}` } });
    if (r.status === 200) follows++;
  }
  for (let i = 0; i < 400; i++) {
    const u = users[i % users.length];
    const r = http.post(`${B}/articles/${slugs[i % slugs.length]}/comments`, JSON.stringify({ comment: { body: 'c' } }), { headers: { 'Content-Type': 'application/json', Authorization: `Token ${u.token}` } });
    if (r.status === 201) comments++;
  }
  if (follows < 100 || comments < 400) throw new Error(`seed: ${follows}/100 follows, ${comments}/400 comments`);
  return { users, slugs, pw };
}
function auth(u) { return { headers: { 'Content-Type': 'application/json', Authorization: `Token ${u.token}` } }; }
function gql(q, u, name) {
  const h = { 'Content-Type': 'application/json' }; if (u) h.Authorization = `Token ${u.token}`;
  return http.post(`${B}/graphql`, JSON.stringify({ query: q }), { headers: h, tags: { group: name } });
}
function groupOf(r) {
  const path = r.url.replace(B, '').split('?')[0];
  if (path === '/graphql') return r.request.body.includes('mutation') ? 'gql_mutation' : 'gql_query';
  if (path === '/users/login') return 'rest_auth';
  if (r.request.method !== 'GET') return 'rest_write';
  if (path === '/articles/feed') return 'rest_read_feed';
  if (path === '/articles') return 'rest_read_list';
  return 'rest_read_item';
}
export default function (d) {
  const u = d.users[Math.floor(Math.random() * d.users.length)];
  const s = d.slugs[Math.floor(Math.random() * d.slugs.length)];
  const x = Math.random();
  let r;
  if (x < 0.20) r = http.get(`${B}/articles?limit=20&offset=${Math.floor(Math.random()*100)}`, { tags: { group: 'rest_read_list' } });
  else if (x < 0.30) r = http.get(`${B}/articles?tag=t3`, { tags: { group: 'rest_read_list' } });
  else if (x < 0.40) r = http.get(`${B}/articles/feed`, Object.assign(auth(u), { tags: { group: 'rest_read_feed' } }));
  else if (x < 0.55) r = http.get(`${B}/articles/${s}`, { tags: { group: 'rest_read_item' } });
  else if (x < 0.62) r = http.get(`${B}/articles/${s}/comments`, { tags: { group: 'rest_read_item' } });
  else if (x < 0.67) r = http.get(`${B}/tags`, { tags: { group: 'rest_read_item' } });
  else if (x < 0.70) r = http.get(`${B}/profiles/${u.name}`, { tags: { group: 'rest_read_item' } });
  else if (x < 0.73) r = http.get(`${B}/user`, Object.assign(auth(u), { tags: { group: 'rest_read_item' } }));
  else if (x < 0.76) r = http.post(`${B}/users/login`, JSON.stringify({ user: { email: u.email, password: d.pw } }), { headers: J.headers, tags: { group: 'rest_auth' } });
  else if (x < 0.80) r = (Math.random() < 0.5 ? http.post : http.del)(`${B}/articles/${s}/favorite`, null, Object.assign(auth(u), { tags: { group: 'rest_write' } }));
  else if (x < 0.83) r = http.post(`${B}/articles/${s}/comments`, JSON.stringify({ comment: { body: 'hi' } }), Object.assign(auth(u), { tags: { group: 'rest_write' } }));
  else if (x < 0.84) r = http.post(`${B}/articles`, JSON.stringify({ article: { title: `t ${Math.random()}`, description: 'd', body: 'b', tagList: ['all'] } }), Object.assign(auth(u), { tags: { group: 'rest_write' } }));
  else if (x < 0.90) r = gql(`{ articles(first: 20) { edges { node { slug title favoritesCount author { username } } } pageInfo { hasNextPage } } }`, null, 'gql_query');
  else if (x < 0.94) r = gql(`{ article(slug: "${s}") { title comments(first: 10) { edges { node { body author { username } } } } } }`, null, 'gql_query');
  else if (x < 0.97) r = gql(`{ feed(first: 20) { edges { node { slug } } } }`, u, 'gql_query');
  else {
    const op = Math.random() < 0.5 ? 'favoriteArticle' : 'unfavoriteArticle';
    r = gql(`mutation { ${op}(slug: "${s}") { article { favoritesCount } } }`, u, 'gql_mutation');
  }
  const group = groupOf(r);
  check(r, { 'not 5xx': (res) => res.status > 0 && res.status < 500 }, { group });
  if (r.url.endsWith('/graphql')) {
    check(r, {
      'gql no server errors': (res) =>
        res.status > 0 && res.status < 500 &&
        (res.status !== 200 || !(res.json('errors') || []).some((e) => ['INTERNAL', 'UNAVAILABLE'].includes(e.extensions && e.extensions.errorType))),
    }, { group });
  }
}
