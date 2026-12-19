import { useSearchParams } from 'react-router';
import { SIGN_IN_URL } from './user';

export function SignInPage() {
  const [params] = useSearchParams();
  return (
    <>
      <h1>Solve real tickets in real repositories</h1>
      <p>Sign in to see the challenges.</p>
      {params.get('signin') === 'failed' && (
        <p role="alert" className="error">
          The sign-in did not work. Please try again.
        </p>
      )}
      <p>
        <a className="button" href={SIGN_IN_URL}>
          Sign in with GitHub
        </a>
      </p>
    </>
  );
}
