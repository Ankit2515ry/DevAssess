import { lazy, Suspense } from 'react';
import { Link, Route, Routes, useMatch } from 'react-router';
import { SignInPage } from './auth/SignInPage';
import { isAdmin, useUser } from './auth/user';
import { UserMenu } from './auth/UserMenu';
import { CatalogPage } from './catalog/CatalogPage';
import { ChallengePage } from './catalog/ChallengePage';
import { ErrorBox } from './components/ErrorBox';
import { ContestPage } from './contests/ContestPage';
import { ContestsPage } from './contests/ContestsPage';

// The editor is large. The browser loads it only when a session is opened.
const SessionPage = lazy(() => import('./session/SessionPage'));
const NewContestPage = lazy(() => import('./contests/NewContestPage'));
const AdminPage = lazy(() => import('./admin/AdminPage'));

export function App() {
  const user = useUser();
  const session = useMatch('/sessions/:id');
  return (
    <>
      <header className="site-header">
        <Link to="/" className="brand">
          DevAssess
        </Link>
        {user.data && (
          <nav aria-label="Pages">
            <Link to="/">Challenges</Link>
            <Link to="/contests">Contests</Link>
          </nav>
        )}
        {user.data && <UserMenu user={user.data} />}
      </header>
      <main className={session && user.data ? 'wide' : undefined}>
        {user.isPending && <p role="status">Loading…</p>}
        {user.isError && (
          <ErrorBox
            title="DevAssess is not available"
            error={user.error}
            busy={user.isFetching}
            onRetry={() => user.refetch()}
          />
        )}
        {user.data === null && <SignInPage />}
        {user.data && (
          <Routes>
            <Route path="/" element={<CatalogPage />} />
            <Route path="/challenges/:slug" element={<ChallengePage />} />
            <Route
              path="/sessions/:id"
              element={
                <Suspense fallback={<p role="status">Loading the editor…</p>}>
                  <SessionPage />
                </Suspense>
              }
            />
            <Route path="/contests" element={<ContestsPage />} />
            <Route path="/contests/:slug" element={<ContestPage />} />
            {isAdmin(user.data) && (
              <Route
                path="/admin/contests/new"
                element={
                  <Suspense fallback={<p role="status">Loading…</p>}>
                    <NewContestPage />
                  </Suspense>
                }
              />
            )}
            {isAdmin(user.data) && (
              <Route
                path="/admin"
                element={
                  <Suspense fallback={<p role="status">Loading…</p>}>
                    <AdminPage />
                  </Suspense>
                }
              />
            )}
            <Route path="*" element={<NotFound />} />
          </Routes>
        )}
      </main>
    </>
  );
}

function NotFound() {
  return (
    <>
      <h1>Page not found</h1>
      <p>
        <Link to="/">Go to the challenges</Link>
      </p>
    </>
  );
}
