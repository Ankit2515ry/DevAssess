import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { USER_KEY } from '../api/queryClient';
import { Bell } from '../notifications/Bell';
import { isAdmin, signOut, type User } from './user';

export function UserMenu({ user }: { user: User }) {
  const queryClient = useQueryClient();
  const leave = useMutation({
    mutationFn: signOut,
    onSuccess: () => {
      queryClient.removeQueries({ predicate: (query) => query.queryKey[0] !== USER_KEY[0] });
      queryClient.setQueryData(USER_KEY, null);
    },
  });
  return (
    <div className="user-menu">
      {leave.isError && <span role="alert">{leave.error.message}</span>}
      <Bell />
      <Link to="/privacy">Privacy</Link>
      {isAdmin(user) && <Link to="/admin">Administration</Link>}
      <span>{user.displayName}</span>
      <button type="button" disabled={leave.isPending} onClick={() => leave.mutate()}>
        Sign out
      </button>
    </div>
  );
}
