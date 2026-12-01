<script setup lang="ts">
import ComparisonSection from "./components/ComparisonSection.vue";
import DownloadSection from "./components/DownloadSection.vue";
import FaqSection from "./components/FaqSection.vue";
import FeaturesSection from "./components/FeaturesSection.vue";
import Footer from "./components/Footer.vue";
import HeroSection from "./components/HeroSection.vue";
import PricingSection from "./components/PricingSection.vue";
import SiteNavbar from "./components/SiteNavbar.vue";
</script>

<template>
  <SiteNavbar />
  <main>
    <HeroSection />
    <FeaturesSection />
    <ComparisonSection />
    <DownloadSection />
    <PricingSection />
    <FaqSection />
  </main>
  <Footer />
</template>
