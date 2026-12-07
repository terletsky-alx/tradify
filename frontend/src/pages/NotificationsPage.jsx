import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router';
import { api } from '../api/client';
import Pagination from '../components/Pagination';
import { formatDateTime } from '../utils/format';

const PAGE_SIZE = 20;

const notifyChanged = () => window.dispatchEvent(new Event('notifications:changed'));

export default function NotificationsPage() {
    const [page, setPage] = useState(null);
    const [pageNumber, setPageNumber] = useState(0);
    const [error, setError] = useState('');
    const navigate = useNavigate();

    const load = useCallback(() => {
        api.get(`/api/notifications?page=${pageNumber}&size=${PAGE_SIZE}`)
            .then(data => { setPage(data); setError(''); })
            .catch(e => setError(e.message));
    }, [pageNumber]);

    useEffect(() => { load(); }, [load]);

    const handleClick = async notification => {
        if (!notification.read) {
            try {
                await api.patch(`/api/notifications/${notification.id}/read`);
                notifyChanged();
            } catch (e) {
                setError(e.message);
                return;
            }
        }
        if (notification.adId) {
            navigate(`/ads/${notification.adId}`);
        } else {
            load();
        }
    };

    const handleReadAll = async () => {
        try {
            await api.patch('/api/notifications/read-all');
            notifyChanged();
            load();
        } catch (e) {
            setError(e.message);
        }
    };

    const hasUnread = page?.content.some(n => !n.read);

    return (
        <main className="container">
            <div className="page-head">
                <h1>Уведомления</h1>
                <button className="btn" onClick={handleReadAll} disabled={!hasUnread}>
                    Прочитать все
                </button>
            </div>

            {error && <p className="error">{error}</p>}
            {!page && !error && <p className="muted">Загрузка...</p>}

            {page && page.content.length === 0 && (
                <div className="empty">Уведомлений пока нет</div>
            )}

            {page && page.content.length > 0 && (
                <ul className="notification-list">
                    {page.content.map(n => (
                        <li key={n.id}>
                            <button
                                type="button"
                                className={`notification-item ${n.read ? '' : 'unread'}`}
                                onClick={() => handleClick(n)}
                            >
                                <span className="notification-dot" aria-hidden="true" />
                                <span className="notification-message">{n.message}</span>
                                <span className="notification-date muted">{formatDateTime(n.createdAt)}</span>
                            </button>
                        </li>
                    ))}
                </ul>
            )}

            <Pagination page={page} onPage={setPageNumber} />
        </main>
    );
}
