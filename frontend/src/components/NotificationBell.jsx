import { useEffect, useState } from 'react';
import { Link, useLocation } from 'react-router';
import { api } from '../api/client';

const POLL_INTERVAL_MS = 15000;

export default function NotificationBell() {
    const [count, setCount] = useState(0);
    const location = useLocation();

    useEffect(() => {
        let cancelled = false;

        const load = () => {
            api.get('/api/notifications/unread-count')
                .then(data => { if (!cancelled) setCount(data?.count ?? 0); })
                .catch(() => {});
        };

        load();
        const timer = setInterval(load, POLL_INTERVAL_MS);
        window.addEventListener('notifications:changed', load);

        return () => {
            cancelled = true;
            clearInterval(timer);
            window.removeEventListener('notifications:changed', load);
        };
    }, [location.pathname]);

    const label = count > 0 ? `Уведомления: ${count} непрочитанных` : 'Уведомления';

    return (
        <Link className="btn bell" to="/notifications" aria-label={label} title={label}>
            <svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none"
                 stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round">
                <path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9" />
                <path d="M10.3 21a1.94 1.94 0 0 0 3.4 0" />
            </svg>
            {count > 0 && <span className="bell-badge">{count > 99 ? '99+' : count}</span>}
        </Link>
    );
}
