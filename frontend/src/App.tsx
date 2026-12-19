import { Link, Route, Routes } from 'react-router';
import { SignInPage } from './auth/SignInPage';
import { useUser } from './auth/user';
import { UserMenu } from './auth/UserMenu';
import { CatalogPage } from './catalog/CatalogPage';
import { ErrorBox } from './components/ErrorBox';

export function App() {
  const user = useUser();
  return (
    <>
      <header className="site-header">
        <Link to="/" className="brand">
          DevAssess
        </Link>
        {user.data && <UserMenu user={user.data} />}
      </header>
      <main>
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
