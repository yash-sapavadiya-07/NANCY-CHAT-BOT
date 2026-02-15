const chatArea = document.getElementById('messagelist');
const statusIndicator = document.getElementById('connectionStatus');
const usernameInput = document.getElementById('usernameInput');
const messageInput = document.getElementById('messageInput');
const sendBtn = document.getElementById('sendBtn');

let socket;
let isConnected = false;

function connect() {
    // Determine protocol: ws:// for http://, wss:// for https://
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const wsUrl = `${protocol}//${window.location.host}`;

    console.log(`Connecting to ${wsUrl}`);
    socket = new WebSocket(wsUrl);

    socket.onopen = (event) => {
        console.log('Connected to server');
        statusIndicator.innerText = 'Connected';
        statusIndicator.classList.add('connected');
        isConnected = true;
    };

    socket.onmessage = (event) => {
        const msg = event.data;
        displayMessage(msg, 'incoming');
    };

    socket.onclose = (event) => {
        console.log('Disconnected from server');
        statusIndicator.innerText = 'Disconnected';
        statusIndicator.classList.remove('connected');
        isConnected = false;
        // Try to reconnect after 3 seconds
        setTimeout(connect, 3000);
    };

    socket.onerror = (error) => {
        console.error('WebSocket Error:', error);
    };
}

function sendMessage() {
    if (!isConnected) return;

    const text = messageInput.value.trim();
    if (text) {
        let username = usernameInput.value.trim() || 'Anonymous';
        // Simple format: "Username: Message"
        // In a real app, use JSON
        const fullMessage = `${username}: ${text}`;

        socket.send(fullMessage);
        displayMessage(fullMessage, 'outgoing');
        messageInput.value = '';
    }
}

function displayMessage(msg, type) {
    const msgDiv = document.createElement('div');
    msgDiv.classList.add('message');
    msgDiv.classList.add(type);

    // Auto-detect username split for basic styling
    // Expect format: "User: Message" or just "Message"
    const splitIndex = msg.indexOf(': ');

    if (splitIndex !== -1 && type === 'incoming') {
        const user = msg.substring(0, splitIndex);
        const text = msg.substring(splitIndex + 2);

        const senderSpan = document.createElement('span');
        senderSpan.classList.add('sender-name');
        senderSpan.innerText = user;

        if (user === 'Nancy') {
            msgDiv.classList.add('gemini-message');
            senderSpan.innerHTML = '✨ Nancy';
        }

        const textDiv = document.createElement('div');
        // Parse Markdown safely
        // defined in index.html via CDN
        if (typeof marked !== 'undefined') {
            textDiv.innerHTML = marked.parse(text);
        } else {
            textDiv.innerText = text;
        }

        msgDiv.appendChild(senderSpan);
        msgDiv.appendChild(textDiv);
    } else {
        // Outgoing messages (usually plain text from input)
        // Check if we want to support markdown in outgoing too
        const textDiv = document.createElement('div');
        if (typeof marked !== 'undefined') {
            // For outgoing, we might want to strip the "Me: " prefix if added locally, 
            // but here msg is just the raw text usually. 
            // Actually, sendMessage() sends "Username: Text".
            // Let's parse the text part.
            const userSplit = msg.indexOf(': ');
            if (userSplit !== -1) {
                const textOnly = msg.substring(userSplit + 2);
                textDiv.innerHTML = marked.parse(textOnly);
            } else {
                textDiv.innerHTML = marked.parse(msg);
            }
        } else {
            msgDiv.innerText = msg;
        }

        if (msgDiv.children.length === 0) {
            msgDiv.appendChild(textDiv);
        }
    }

    chatArea.appendChild(msgDiv);
    chatArea.scrollTop = chatArea.scrollHeight;
}

// Event Listeners
sendBtn.addEventListener('click', sendMessage);

messageInput.addEventListener('keypress', (e) => {
    if (e.key === 'Enter') {
        sendMessage();
    }
});

// --- Interactive Buttons Logic ---

const emojiBtn = document.getElementById('emojiBtn');
const micBtn = document.getElementById('micBtn');

if (emojiBtn) {
    emojiBtn.addEventListener('click', () => {
        // Simple emoji insert for demo
        messageInput.value += "😊";
        messageInput.focus();
    });
}

let isRecording = false;
if (micBtn) {
    micBtn.addEventListener('click', () => {
        isRecording = !isRecording;
        if (isRecording) {
            micBtn.style.backgroundColor = "rgba(255, 0, 0, 0.5)";
            micBtn.style.color = "white";
            micBtn.style.boxShadow = "0 0 15px red";
            messageInput.placeholder = "Recording... (Click mic to stop)";
        } else {
            micBtn.style.backgroundColor = "";
            micBtn.style.color = "";
            micBtn.style.boxShadow = "";
            messageInput.placeholder = "Type a message";
            messageInput.value += " [Voice Message] ";
            messageInput.focus();
        }
    });
}

// Initial Connection
connect();
