# Dockerfile for geo-sleuth backend
FROM python:3.11-slim-bookworm

# Avoid prompts from debian frontend
ENV DEBIAN_FRONTEND=noninteractive \
    PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    UV_SYSTEM_PYTHON=1 \
    PORT=8000 \
    CLAUDE_SKILL_DIR=/app/skills/geo-sleuth

WORKDIR /app

# Install system dependencies including curl, git, chromium for browser checks, and imaging libraries
RUN apt-get update && apt-get install -y --no-install-recommends \
    curl \
    git \
    ca-certificates \
    libgl1 \
    libglib2.0-0 \
    tesseract-ocr \
    chromium \
    chromium-driver \
    && rm -rf /var/lib/apt/lists/*

# Install uv (fast Python package manager)
RUN curl -LsSf https://astral.sh/uv/install.sh | sh
ENV PATH="/root/.local/bin:${PATH}"

# Copy requirements and install python packages
COPY backend/requirements.txt /app/requirements.txt
RUN uv pip install --system -r /app/requirements.txt

# Copy geo-sleuth skills and scripts
COPY backend/skills /app/skills

# Copy backend application code
COPY backend/*.py /app/

# Ensure scripts have execute permissions
RUN chmod +x /app/skills/geo-sleuth/scripts/*.py

# Run doctor check at build time to verify environment
RUN python3 /app/skills/geo-sleuth/scripts/doctor.py

# Expose HTTP port
EXPOSE 8000

# Start FastAPI server via uvicorn
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8000"]
