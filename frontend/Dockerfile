FROM nginx:1.27-alpine

COPY nginx.conf /etc/nginx/conf.d/default.conf

WORKDIR /usr/share/nginx/html
COPY index.html ./
COPY css ./css
COPY js ./js
COPY images ./images
COPY data ./data
COPY vendor ./vendor

EXPOSE 80

HEALTHCHECK --interval=10s --timeout=4s --start-period=5s --retries=5 \
    CMD wget -q -O /dev/null http://127.0.0.1:80/ || exit 1
