package com.urbanpulse.audit.pagination;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageParametersTest {

    @Test
    void shouldExposeTheCommonDefaults() {
        assertThat(PageParameters.DEFAULT_PAGE).isZero();
        assertThat(PageParameters.DEFAULT_SIZE).isEqualTo(20);
        assertThat(PageParameters.MAX_SIZE).isEqualTo(100);
    }

    @Test
    void shouldBuildPageWithinLimits() {
        Pageable pageable = PageParameters.of(2, 100, Sort.by(Sort.Direction.DESC, "occurredAt"));

        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(100);
    }

    @Test
    void shouldRejectNegativePage() {
        assertThatThrownBy(() -> PageParameters.of(-1, 20, Sort.unsorted()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("page");
    }

    @Test
    void shouldRejectSizeOutOfRange() {
        assertThatThrownBy(() -> PageParameters.of(0, 0, Sort.unsorted()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("size");
        assertThatThrownBy(() -> PageParameters.of(0, 101, Sort.unsorted()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("100");
    }

    @Test
    void shouldAddEventIdAsLastSortCriterionForAStableOrder() {
        Sort sort = PageParameters.of(0, 20, Sort.by(Sort.Direction.DESC, "occurredAt")).getSort();

        assertThat(sort.toList()).extracting(Sort.Order::getProperty).containsExactly("occurredAt", "eventId");
        assertThat(sort.getOrderFor("occurredAt").getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void shouldSortByEventIdWhenNoOrderIsGiven() {
        assertThat(PageParameters.of(0, 20, null).getSort().toList())
                .extracting(Sort.Order::getProperty).containsExactly("eventId");
    }

    @Test
    void shouldNotRepeatEventIdWhenItIsAlreadyInTheSort() {
        Sort sort = PageParameters.of(0, 20, Sort.by(Sort.Direction.DESC, "eventId")).getSort();

        assertThat(sort.toList()).hasSize(1);
        assertThat(sort.getOrderFor("eventId").getDirection()).isEqualTo(Sort.Direction.DESC);
    }
}
