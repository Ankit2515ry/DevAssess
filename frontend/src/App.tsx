import { Link, Route, Routes } from 'react-router';
import { CatalogPage } from './catalog/CatalogPage';

export function App() {
  return (
    <>
      <header className="site-header">
        <Link to="/" className="brand">
          DevAssess
        </Link>
      </header>
      <main>
        <Routes>
          <Route path="/" element={<CatalogPage />} />
          <Route path="*" element={<NotFound />} />
        </Routes>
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
