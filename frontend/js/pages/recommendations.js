function recommendationsView() {
    return `${pageHeading("Khám phá món ăn", "Danh mục đang được cập nhật. Chưa đưa ra gợi ý theo ngân sách calo khi dữ liệu chưa đầy đủ.")}
        <section class="surface surface-pad"><p>${esc(state.catalogError || (state.catalogLoading ? "Đang tải..." : ""))}</p>
        <div class="food-grid">${foods.map(food => foodCard(food)).join("")}</div>
        ${button("Nhận diện và ghi món", "recognition-upload", "primary", "camera")}</section>`;
}
