//! Whether each cook state says that the cook has reached its target: the rule the cook progress
//! and the cook events share.

use rotisseur_domain::model::CookState;

#[test]
fn every_state_sets_keeps_or_clears_the_target_reached() {
    let expected = [
        (CookState::Idle, Some(false)),
        (CookState::TargetSet, Some(false)),
        (CookState::Cooking, Some(false)),
        (CookState::TargetReached, Some(true)),
        (CookState::Resting, None),
        (CookState::Ended, None),
        (CookState::Unknown { raw: 3 }, None),
    ];
    for (state, target_reached) in expected {
        assert_eq!(state.target_reached(), target_reached, "{state:?}");
    }
}
