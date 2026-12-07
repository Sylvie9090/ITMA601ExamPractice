<?php
declare(strict_types=1);

header('Content-Type: application/json; charset=utf-8');
header('Access-Control-Allow-Origin: *');
header('Access-Control-Allow-Headers: Content-Type, Authorization');
header('Access-Control-Allow-Methods: GET, POST, OPTIONS');

const MAX_PDF_BYTES = 15728640;

function respond(int $status, array $data): void
{
    http_response_code($status);
    echo json_encode($data, JSON_UNESCAPED_SLASHES);
    exit;
}

function database(): PDO
{
    static $pdo = null;
    if ($pdo instanceof PDO) {
        return $pdo;
    }
    $pdo = new PDO(
        'mysql:host=127.0.0.1;dbname=campus_print;charset=utf8mb4',
        'root',
        '',
        [PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION, PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC]
    );
    return $pdo;
}

function input(): array
{
    $data = json_decode(file_get_contents('php://input'), true);
    return is_array($data) ? $data : [];
}

function requireMethod(string $method): void
{
    if ($_SERVER['REQUEST_METHOD'] !== $method) {
        respond(405, ['error' => 'Method not allowed']);
    }
}

function currentUser(): array
{
    $headers = function_exists('getallheaders') ? getallheaders() : [];
    $authorization = $headers['Authorization'] ?? $headers['authorization'] ?? '';
    if (!preg_match('/^Bearer\s+([a-f0-9]{64})$/i', $authorization, $matches)) {
        respond(401, ['error' => 'Sign in required']);
    }

    $statement = database()->prepare(
        'SELECT u.user_id, u.full_name, u.email, u.phone, u.username, u.role
         FROM ApiTokens t JOIN Users u ON u.user_id = t.user_id
         WHERE t.token_hash = ? AND t.expires_at > NOW()'
    );
    $statement->execute([hash('sha256', $matches[1])]);
    $user = $statement->fetch();
    if (!$user) {
        respond(401, ['error' => 'Session expired']);
    }
    return $user;
}

function requireRole(array $user, string $role): void
{
    if ($user['role'] !== $role) {
        respond(403, ['error' => 'Not permitted']);
    }
}

function validContact(string $email, string $phone): bool
{
    $digits = preg_replace('/\D/', '', $phone);
    return filter_var($email, FILTER_VALIDATE_EMAIL) !== false
        && preg_match('/^\+?[0-9(). -]+$/', $phone) === 1
        && strlen($digits) >= 10;
}

function storePdf(?array $file): ?string
{
    if (!$file || $file['error'] === UPLOAD_ERR_NO_FILE) {
        return null;
    }
    if ($file['error'] !== UPLOAD_ERR_OK || $file['size'] > MAX_PDF_BYTES) {
        respond(400, ['error' => 'PDF must be no larger than 15 MB']);
    }
    $mime = (new finfo(FILEINFO_MIME_TYPE))->file($file['tmp_name']);
    $handle = fopen($file['tmp_name'], 'rb');
    $signature = $handle ? fread($handle, 5) : '';
    if ($handle) {
        fclose($handle);
    }
    if ($mime !== 'application/pdf' || $signature !== '%PDF-') {
        respond(400, ['error' => 'A valid PDF is required']);
    }

    $directory = __DIR__ . DIRECTORY_SEPARATOR . 'uploads';
    if (!is_dir($directory) && !mkdir($directory, 0750, true) && !is_dir($directory)) {
        respond(500, ['error' => 'Unable to save PDF']);
    }
    $name = bin2hex(random_bytes(16)) . '.pdf';
    if (!move_uploaded_file($file['tmp_name'], $directory . DIRECTORY_SEPARATOR . $name)) {
        respond(500, ['error' => 'Unable to save PDF']);
    }
    return 'uploads/' . $name;
}

function requestFields(bool $fileRequired): array
{
    $title = trim((string)($_POST['document_title'] ?? ''));
    $pages = filter_var($_POST['page_count'] ?? null, FILTER_VALIDATE_INT);
    $copies = filter_var($_POST['copies'] ?? null, FILTER_VALIDATE_INT);
    $mode = (string)($_POST['print_mode'] ?? '');
    if ($title === '' || strlen($title) > 255 || $pages === false || $pages < 1
        || $copies === false || $copies < 1
        || !in_array($mode, ['black_and_white', 'colour'], true)) {
        respond(400, ['error' => 'Enter a title, positive page and copy counts, and print mode']);
    }
    if ($fileRequired && !isset($_FILES['file'])) {
        respond(400, ['error' => 'Choose a PDF']);
    }
    return [$title, $pages, $copies, $mode];
}

function createUserAccount(array $data, string $role): void
{
    $fullName = trim((string)($data['full_name'] ?? ''));
    $email = trim((string)($data['email'] ?? ''));
    $phone = trim((string)($data['phone'] ?? ''));
    $username = trim((string)($data['username'] ?? ''));
    $password = (string)($data['password'] ?? '');
    if ($fullName === '' || strlen($fullName) > 100 || !validContact($email, $phone)
        || strlen($email) > 254 || strlen($phone) > 30
        || !preg_match('/^[A-Za-z0-9_.-]{3,50}$/', $username) || strlen($password) < 8
        || !in_array($role, ['staff_requester', 'print_operator'], true)) {
        respond(400, ['error' => 'Check the name, email, phone, username, and password']);
    }

    try {
        $statement = database()->prepare(
            'INSERT INTO Users (full_name, email, phone, username, password_hash, role)
             VALUES (?, ?, ?, ?, ?, ?)'
        );
        $statement->execute([$fullName, $email, $phone, $username, password_hash($password, PASSWORD_DEFAULT), $role]);
    } catch (PDOException $exception) {
        if ($exception->getCode() === '23000') {
            respond(409, ['error' => 'Email, phone, or username already exists']);
        }
        throw $exception;
    }
}

function routeRequest(array $user, int $requestId): array
{
    $statement = database()->prepare('SELECT * FROM PrintRequests WHERE request_id = ?');
    $statement->execute([$requestId]);
    $request = $statement->fetch();
    if (!$request) {
        respond(404, ['error' => 'Request not found']);
    }
    if ($user['role'] === 'staff_requester' && (int)$request['requester_id'] !== (int)$user['user_id']) {
        respond(403, ['error' => 'Not permitted']);
    }
    return $request;
}

try {
    if ($_SERVER['REQUEST_METHOD'] === 'OPTIONS') {
        http_response_code(204);
        exit;
    }
    $route = trim((string)($_GET['path'] ?? ''), '/');
    $parts = $route === '' ? [] : explode('/', $route);
    $method = $_SERVER['REQUEST_METHOD'];

    if ($route === 'login') {
        requireMethod('POST');
        $data = input();
        $statement = database()->prepare('SELECT * FROM Users WHERE username = ?');
        $statement->execute([trim((string)($data['username'] ?? ''))]);
        $user = $statement->fetch();
        if (!$user || !password_verify((string)($data['password'] ?? ''), $user['password_hash'])) {
            respond(401, ['error' => 'Invalid username or password']);
        }
        $token = bin2hex(random_bytes(32));
        $statement = database()->prepare(
            'INSERT INTO ApiTokens (user_id, token_hash, expires_at) VALUES (?, ?, DATE_ADD(NOW(), INTERVAL 30 DAY))'
        );
        $statement->execute([$user['user_id'], hash('sha256', $token)]);
        unset($user['password_hash']);
        respond(200, ['token' => $token, 'user' => $user]);
    }

    if ($route === 'signup') {
        requireMethod('POST');
        $data = input();
        $role = (string)($data['role'] ?? '');
        if (!in_array($role, ['staff_requester', 'print_operator'], true)) {
            respond(400, ['error' => 'Choose a valid role']);
        }
        createUserAccount($data, $role);
        respond(201, ['ok' => true]);
    }

    $user = currentUser();

    if ($route === 'logout') {
        requireMethod('POST');
        $headers = function_exists('getallheaders') ? getallheaders() : [];
        preg_match('/^Bearer\s+([a-f0-9]{64})$/i', $headers['Authorization'] ?? $headers['authorization'] ?? '', $matches);
        database()->prepare('DELETE FROM ApiTokens WHERE token_hash = ?')->execute([hash('sha256', $matches[1])]);
        respond(200, ['ok' => true]);
    }

    if ($route === 'register') {
        requireMethod('POST');
        requireRole($user, 'print_operator');
        createUserAccount(input(), 'staff_requester');
        respond(201, ['ok' => true]);
    }

    if ($route === 'requests' && $method === 'GET') {
        $history = ($_GET['history'] ?? '') === '1';
        if ($history) {
            requireRole($user, 'print_operator');
            $where = 'r.deleted_at IS NOT NULL';
        } else {
            $where = 'r.deleted_at IS NULL';
        }
        $sql = 'SELECT r.request_id, r.requester_id, r.document_title, r.page_count, r.copies,
                       r.print_mode,
                       CASE WHEN r.deleted_at IS NOT NULL THEN "cancelled" ELSE r.status END AS status,
                       r.created_at, u.full_name AS requester_name
                FROM PrintRequests r JOIN Users u ON u.user_id = r.requester_id
                WHERE ' . $where;
        $parameters = [];
        if ($user['role'] === 'staff_requester') {
            $sql .= ' AND r.requester_id = ?';
            $parameters[] = $user['user_id'];
        }
        $sql .= ' ORDER BY r.created_at DESC';
        $statement = database()->prepare($sql);
        $statement->execute($parameters);
        respond(200, ['requests' => $statement->fetchAll()]);
    }

    if ($route === 'requests' && $method === 'POST') {
        requireRole($user, 'staff_requester');
        [$title, $pages, $copies, $mode] = requestFields(true);
        $filePath = storePdf($_FILES['file'] ?? null);
        if ($filePath === null) {
            respond(400, ['error' => 'Choose a PDF']);
        }
        $statement = database()->prepare(
            'INSERT INTO PrintRequests (requester_id, document_title, page_count, copies, print_mode, file_path)
             VALUES (?, ?, ?, ?, ?, ?)'
        );
        $statement->execute([$user['user_id'], $title, $pages, $copies, $mode, $filePath]);
        respond(201, ['ok' => true, 'request_id' => database()->lastInsertId()]);
    }

    if (count($parts) === 3 && $parts[0] === 'requests' && ctype_digit($parts[1])) {
        $requestId = (int)$parts[1];
        $action = $parts[2];
        $request = routeRequest($user, $requestId);

        if ($action === 'update') {
            requireMethod('POST');
            requireRole($user, 'staff_requester');
            if ($request['deleted_at'] !== null || $request['status'] !== 'pending') {
                respond(409, ['error' => 'Only pending requests can be edited']);
            }
            [$title, $pages, $copies, $mode] = requestFields(false);
            $filePath = storePdf($_FILES['file'] ?? null) ?? $request['file_path'];
            database()->prepare(
                'UPDATE PrintRequests SET document_title = ?, page_count = ?, copies = ?, print_mode = ?, file_path = ?
                 WHERE request_id = ? AND requester_id = ? AND status = "pending" AND deleted_at IS NULL'
            )->execute([$title, $pages, $copies, $mode, $filePath, $requestId, $user['user_id']]);
            respond(200, ['ok' => true]);
        }

        if ($action === 'cancel') {
            requireMethod('POST');
            requireRole($user, 'staff_requester');
            if ($request['deleted_at'] !== null || !in_array($request['status'], ['pending', 'in_progress'], true)) {
                respond(409, ['error' => 'Only pending or in-progress requests can be cancelled']);
            }
            database()->prepare(
                'UPDATE PrintRequests SET deleted_at = NOW()
                 WHERE request_id = ? AND requester_id = ? AND status IN ("pending", "in_progress") AND deleted_at IS NULL'
            )->execute([$requestId, $user['user_id']]);
            respond(200, ['ok' => true]);
        }

        if ($action === 'status') {
            requireMethod('POST');
            requireRole($user, 'print_operator');
            $status = (string)(input()['status'] ?? '');
            $allowed = ($request['status'] === 'pending' && $status === 'in_progress')
                || ($request['status'] === 'in_progress' && $status === 'ready');
            if (!$allowed || $request['deleted_at'] !== null) {
                respond(409, ['error' => 'Invalid status change']);
            }
            database()->prepare(
                'UPDATE PrintRequests SET status = ? WHERE request_id = ? AND status = ? AND deleted_at IS NULL'
            )->execute([$status, $requestId, $request['status']]);
            respond(200, ['ok' => true]);
        }

        if ($action === 'file') {
            requireMethod('GET');
            $path = __DIR__ . DIRECTORY_SEPARATOR . str_replace('/', DIRECTORY_SEPARATOR, $request['file_path']);
            if (!is_file($path)) {
                respond(404, ['error' => 'PDF not found']);
            }
            header_remove('Content-Type');
            header('Content-Type: application/pdf');
            header('Content-Disposition: attachment; filename="request-' . $requestId . '.pdf"');
            header('Content-Length: ' . filesize($path));
            readfile($path);
            exit;
        }
    }

    respond(404, ['error' => 'Endpoint not found']);
} catch (Throwable $exception) {
    error_log((string)$exception);
    respond(500, ['error' => 'Server error']);
}
