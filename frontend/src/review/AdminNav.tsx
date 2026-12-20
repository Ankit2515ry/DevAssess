import { NavLink } from 'react-router';

/** The pages for administrators. */
export function AdminNav() {
  return (
    <nav className="admin-nav" aria-label="Administration">
      <NavLink to="/admin" end>
        Operations
      </NavLink>
      <NavLink to="/admin/reviews">Reviews</NavLink>
      <NavLink to="/admin/regrades">Grade again</NavLink>
      <NavLink to="/admin/audit">Audit log</NavLink>
    </nav>
  );
}
